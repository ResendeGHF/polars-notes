package com.xnotes.ui

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.xnotes.core.geometry.Rect
import com.xnotes.core.model.MermaidPng
import com.xnotes.core.model.TableLook
import com.xnotes.core.model.TableItem
import com.xnotes.math.AngleMode
import com.xnotes.math.Evaluator
import com.xnotes.math.ExpressionParser
import com.xnotes.math.MathCatalog
import com.xnotes.math.MatrixBundle
import com.xnotes.math.MatrixCalc
import com.xnotes.math.MatrixEvalValue
import com.xnotes.math.OdeMethod
import com.xnotes.math.Symbolic
import com.xnotes.math.Units
import com.xnotes.math.toText
import com.xnotes.math.toFracText
import com.xnotes.math.toFracLatex
import com.xnotes.python.ComputeManager
import com.xnotes.python.KernelResult
import com.xnotes.python.PythonEngineState
import com.xnotes.python.PythonNotebookState
import com.xnotes.python.PythonOutput
import com.xnotes.python.SandboxStore
import com.xnotes.settings.Preferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.max

internal const val VLM_POLICY_ALLOW = "allow"
internal const val VLM_POLICY_DENY = "deny"
internal const val VLM_POLICY_ASK = "ask"

internal data class MathStudioToolSpec(
    val name: String,
    val pane: String,
    val title: String,
    val description: String,
    val parameters: JSONObject,
) {
    fun toVlmTool(): com.xnotes.platform.VlmTool =
        com.xnotes.platform.VlmTool(name, description, parameters)
}

internal object MathStudioCatalog {
    private fun schema(properties: Map<String, JSONObject>, required: List<String> = emptyList()): JSONObject =
        JSONObject()
            .put("type", "object")
            .put("properties", JSONObject().apply { for ((k, v) in properties) put(k, v) })
            .apply { if (required.isNotEmpty()) put("required", JSONArray(required)) }

    private fun str(desc: String) = JSONObject().put("type", "string").put("description", desc)
    private fun num(desc: String) = JSONObject().put("type", "number").put("description", desc)
    private fun bool(desc: String) = JSONObject().put("type", "boolean").put("description", desc)
    private fun arr(desc: String, item: String = "string") =
        JSONObject().put("type", "array").put("description", desc)
            .put("items", JSONObject().put("type", item))

    private fun withInstanceTarget(params: JSONObject): JSONObject {
        val props = params.optJSONObject("properties") ?: JSONObject().also { params.put("properties", it) }
        if (!props.has("instance_id")) {
            props.put(
                "instance_id",
                str(
                    "Optional Math Studio instance workspace id returned by math_studio_create_instance " +
                        "or math_studio_list_instances. Omit it to reuse the instance already active in this request; " +
                        "use 'note' only to target the note's main Math Studio workspace explicitly.",
                ),
            )
        }
        if (!props.has("instance_name")) {
            props.put(
                "instance_name",
                str(
                    "Optional existing instance name to target, or a descriptive name for a new instance " +
                        "when no instance is active yet in this request.",
                ),
            )
        }
        return params
    }

    private fun spec(
        name: String,
        pane: String,
        title: String,
        desc: String,
        params: JSONObject,
        targetable: Boolean = true,
    ) = MathStudioToolSpec(name, pane, title, desc, if (targetable) withInstanceTarget(params) else params)

    val all: List<MathStudioToolSpec> = listOf(
        // Calculator
        spec(
            "math_calculator_evaluate", "Calculator", "Evaluate expression",
            "Evaluate a calculator expression (plain math or LaTeX syntax) in the Math Studio Calculator pane. Returns the displayed result or error.",
            schema(mapOf(
                "expression" to str("Expression to evaluate, e.g. 2+3*4 or sqrt(2)."),
                "angle" to str("Optional angle mode: radians (default) or degrees."),
            ), listOf("expression")),
        ),
        spec(
            "math_calculator_clear", "Calculator", "Clear calculator",
            "Clear the Calculator input, result and error.",
            schema(emptyMap()),
        ),
        spec(
            "math_calculator_insert_result", "Calculator", "Insert calculator result",
            "Insert the Calculator's current result as a formula in the active note or canvas.",
            schema(emptyMap()),
        ),

        // Solver
        spec(
            "math_solver_solve", "Solver", "Solve or compute in Solver",
            "Configure and run the Solver pane. Operations: evaluate, simplify, derivative, integral, definite, deriv_at, limit, taylor, solve, ode, montecarlo. Returns result, detail and LaTeX.",
            schema(mapOf(
                "input" to str("Expression or equation input."),
                "op" to str("Operation name (default evaluate)."),
                "variable" to str("Variable, default x."),
                "at" to str("Evaluation/expansion/solve point."),
                "from" to str("Lower bound."),
                "to" to str("Upper bound."),
                "order" to str("Derivative/Taylor order."),
                "y0" to str("ODE initial y value."),
                "ode_method" to str("OdeMethod name, e.g. RK45."),
                "method" to str("auto, symbolic or numeric."),
                "samples" to str("Monte Carlo sample count."),
                "seed" to str("Monte Carlo seed."),
            ), listOf("input")),
        ),
        spec(
            "math_solver_insert_result", "Solver", "Insert Solver result",
            "Insert the Solver's current formula result into the active note or canvas.",
            schema(emptyMap()),
        ),

        // Graph 2D
        spec(
            "math_graph2d_configure", "Graph 2D", "Configure 2D graph",
            "Configure the 2D plotter: mode (CARTESIAN, POLAR, PARAMETRIC, IMPLICIT, COMPLEX), expressions, domain and grid.",
            schema(mapOf(
                "mode" to str("CARTESIAN, POLAR, PARAMETRIC, IMPLICIT or COMPLEX."),
                "expressions" to arr("Expressions for Cartesian/Polar modes."),
                "param_x" to arr("Parametric x(t) expressions."),
                "param_y" to arr("Parametric y(t) expressions."),
                "implicit" to arr("Implicit equations."),
                "complex" to str("Complex function f(z)."),
                "polar_turns" to str("Number of polar turns."),
                "x_min" to num("X minimum."), "x_max" to num("X maximum."),
                "y_min" to num("Y minimum."), "y_max" to num("Y maximum."),
                "grid" to bool("Show grid."),
                "reset_view" to bool("Reset the view window first."),
            )),
        ),
        spec(
            "math_graph2d_insert", "Graph 2D", "Insert 2D graph",
            "Run optional configuration then export and insert the 2D graph into the active note/canvas.",
            schema(mapOf(
                "mode" to str("Optional mode."),
                "expressions" to arr("Optional expressions."),
                "implicit" to arr("Optional implicit equations."),
            )),
        ),

        // Graph 3D
        spec(
            "math_graph3d_configure", "Graph 3D", "Configure 3D graph",
            "Configure the 3D surface plotter: mode, expressions/parametric surfaces, domain, component, grid and resolution.",
            schema(mapOf(
                "mode" to str("CARTESIAN, CYLINDRICAL, SPHERICAL, PARAMETRIC, IMPLICIT or COMPLEX."),
                "expressions" to arr("Expressions for the selected mode."),
                "param_x" to arr("Parametric x(u,v) expressions."),
                "param_y" to arr("Parametric y(u,v) expressions."),
                "param_z" to arr("Parametric z(u,v) expressions."),
                "complex" to str("Complex expression f(z)."),
                "component" to str("REAL, IMAG, MAGNITUDE or ARGUMENT."),
                "x_min" to num("X minimum."), "x_max" to num("X maximum."),
                "y_min" to num("Y minimum."), "y_max" to num("Y maximum."),
                "z_min" to num("Z minimum."), "z_max" to num("Z maximum."),
                "grid" to bool("Show grid."), "lock_domain" to bool("Lock domain while zooming."),
                "resolution" to num("Mesh resolution."),
            )),
        ),
        spec(
            "math_graph3d_insert", "Graph 3D", "Insert 3D graph",
            "Run optional configuration then export and insert the 3D graph into the active note/canvas.",
            schema(mapOf(
                "mode" to str("Optional mode."),
                "expressions" to arr("Optional expressions."),
                "complex" to str("Optional complex expression."),
            )),
        ),

        // Fields
        spec(
            "math_fields_configure", "Fields", "Configure fields",
            "Configure scalar/vector 2D/3D fields, ranges, probe, palette, grid and path settings.",
            schema(mapOf(
                "mode" to str("SCALAR_2D, VECTOR_2D, SCALAR_3D or VECTOR_3D."),
                "scalar2" to arr("Scalar 2D functions f(x,y)."),
                "vector2" to JSONObject().put("type", "array").put("description", "Vector 2D fields, each as a [P, Q] pair of expressions.")
                    .put("items", JSONObject().put("type", "array").put("items", JSONObject().put("type", "string"))),
                "scalar3" to arr("Scalar 3D functions f(x,y,z)."),
                "vector3" to JSONObject().put("type", "array").put("description", "Vector 3D fields, each as a [P, Q, R] triple of expressions.")
                    .put("items", JSONObject().put("type", "array").put("items", JSONObject().put("type", "string"))),
                "x_range" to str("X half-range."), "y_range" to str("Y half-range."), "z_range" to str("Z half-range."),
                "center_x" to str("X centre."), "center_y" to str("Y centre."), "center_z" to str("Z centre."),
                "density" to num("Arrow/sample density."), "level" to num("Scalar 3D level fraction."),
                "palette" to str("Field palette name, e.g. JET."),
                "grid" to bool("Show grid."), "color_by_value" to bool("Colour vectors by magnitude."),
            )),
        ),
        spec(
            "math_fields_insert", "Fields", "Insert fields image",
            "Export the current Fields view as a PNG and insert it into the active note/canvas.",
            schema(emptyMap()),
        ),

        // Calculus
        spec(
            "math_calculus_compute", "Calculus", "Compute calculus tool",
            "Run one numerical Calculus tool: derivative, integral, ode, root, limit or series, with its inputs.",
            schema(mapOf(
                "tool" to str("derivative, integral, ode, root, limit or series."),
                "expression" to str("Expression in x (or the chosen variable)."),
                "variable" to str("Variable, default x."),
                "at" to str("Evaluation point for derivative/limit."),
                "order" to str("Derivative order."),
                "a" to str("Integral lower bound."), "b" to str("Integral upper bound."),
                "method" to str("Integral method, e.g. adaptive."),
                "ode_expression" to str("ODE right-hand side f(x,y)."),
                "x0" to str("ODE x0."), "y0" to str("ODE y0."), "x1" to str("ODE x1."),
                "steps" to str("ODE steps."), "ode_method" to str("ODE method name."),
                "root_a" to str("Root bracket left."), "root_b" to str("Root bracket right."),
                "guess" to str("Root initial guess."), "root_method" to str("bisection, newton or secant."),
                "series_expression" to str("Series term a(n)."),
                "series_from" to str("Series start n."), "series_to" to str("Series end n."),
            )),
        ),
        spec(
            "math_calculus_insert_result", "Calculus", "Insert calculus result",
            "Insert the current Calculus result into the active note/canvas as a formula.",
            schema(emptyMap()),
        ),

        // Symbolic
        spec(
            "math_symbolic_compute", "Symbolic", "Compute symbolic operation",
            "Run Symbolic pane: derivative, second_derivative, integral, simplify, expand, taylor, solve or limit.",
            schema(mapOf(
                "operation" to str("derivative, second_derivative, integral, simplify, expand, taylor, solve or limit."),
                "expression" to str("Expression to process."),
                "variable" to str("Variable, default x."),
                "at" to str("Point for taylor/limit."), "order" to str("Taylor order."),
            ), listOf("expression")),
        ),
        spec(
            "math_symbolic_insert_result", "Symbolic", "Insert symbolic result",
            "Insert the Symbolic pane's current result into the active note/canvas.",
            schema(emptyMap()),
        ),

        // Units
        spec(
            "math_units_convert", "Units", "Convert units",
            "Convert a value between units in the Units pane and return the converted value and equivalents.",
            schema(mapOf(
                "value" to str("Value or expression to convert."),
                "from" to str("Source unit symbol or name."),
                "to" to str("Target unit symbol or name."),
                "category" to str("Optional category name, e.g. Length, Mass, Temperature."),
            ), listOf("value", "from", "to")),
        ),

        // Data lab
        spec(
            "math_data_import_csv", "Data lab", "Import CSV into Data lab",
            "Import CSV/tabular text into the Data lab. mode can be PAIRS, XYERR or TABLE.",
            schema(mapOf(
                "csv" to str("CSV or whitespace/tab separated data text."),
                "mode" to str("PAIRS, XYERR or TABLE (default PAIRS)."),
                "name" to str("Optional series/table base name."),
            ), listOf("csv")),
        ),
        spec(
            "math_data_configure", "Data lab", "Configure Data lab",
            "Configure Data lab title, axis labels, ranges, scales, palette, grid and tangent settings.",
            schema(mapOf(
                "title" to str("Chart title."), "x_label" to str("X axis label."), "y_label" to str("Y axis label."),
                "x_min" to num("X minimum."), "x_max" to num("X maximum."),
                "y_min" to num("Y minimum."), "y_max" to num("Y maximum."),
                "x_scale" to str("LINEAR, LOG10 or POWER."), "y_scale" to str("LINEAR, LOG10 or POWER."),
                "palette" to str("STUDIO, TABLEAU, PASTEL or NEON."),
                "grid" to bool("Show grid."), "show_tangents" to bool("Show tangents."),
            )),
        ),
        spec(
            "math_data_insert", "Data lab", "Insert Data lab chart",
            "Export the current Data lab chart as PNG and insert it into the active note/canvas.",
            schema(emptyMap()),
        ),

        // Matrix
        spec(
            "math_matrix_add", "Matrix", "Add matrix",
            "Add a named matrix to the Matrix pane from rows of cells or CSV text.",
            schema(mapOf(
                "name" to str("Matrix name (optional; auto-assigned when omitted)."),
                "cells" to JSONObject().put("type", "array").put("description", "Rows of cell strings.")
                    .put("items", JSONObject().put("type", "array").put("items", JSONObject().put("type", "string"))),
                "csv" to str("CSV/tab text to parse as rows."),
            )),
        ),
        spec(
            "math_matrix_set_cells", "Matrix", "Set matrix cells",
            "Replace or set cells of an existing matrix by name.",
            schema(mapOf(
                "name" to str("Existing matrix name."),
                "cells" to JSONObject().put("type", "array").put("description", "New rows of cells.")
                    .put("items", JSONObject().put("type", "array").put("items", JSONObject().put("type", "string"))),
            ), listOf("name", "cells")),
        ),
        spec(
            "math_matrix_evaluate", "Matrix", "Evaluate matrix expression",
            "Evaluate a matrix expression in the Matrix pane (e.g. A*B, det(A), inv(A)).",
            schema(mapOf(
                "expression" to str("Matrix expression."),
                "fractions" to bool("Show exact fractions."),
            ), listOf("expression")),
        ),
        spec(
            "math_matrix_remove", "Matrix", "Remove matrix",
            "Remove a named matrix from the Matrix pane.",
            schema(mapOf("name" to str("Matrix name.")), listOf("name")),
        ),
        spec(
            "math_matrix_insert_result", "Matrix", "Insert matrix result",
            "Place the Matrix pane's current result on the active note/canvas: matrices become native tables, scalars become numbers, and multi-part results (LU, SVD, eigen, QR) place their parts as labelled tables/numbers.",
            schema(mapOf(
                "expression" to str("Optional matrix expression to evaluate before placing."),
                "fractions" to bool("Show exact fractions in the placed values."),
                "part" to str("Optional bundle part label to place alone, e.g. U, Σ, L."),
            )),
        ),

        // Python
        spec(
            "math_python_start_engine", "Python", "Start Python engine",
            "Start the shared Python compute engine and register this note's Python session.",
            schema(emptyMap()),
        ),
        spec(
            "math_python_stop_engine", "Python", "Stop Python engine",
            "Stop the shared Python compute engine (all notebook sessions). Requires user approval under the secure policy.",
            schema(emptyMap()),
        ),
        spec(
            "math_python_shutdown_notebook", "Python", "Shutdown notebook kernel",
            "Shut down this note's Python kernel session, clearing its namespace but keeping files and cells.",
            schema(emptyMap()),
        ),
        spec(
            "math_python_add_cell", "Python", "Add notebook cell",
            "Add a code or markdown cell to this note's Python notebook. Returns the cell id.",
            schema(mapOf(
                "code" to str("Cell source (optional)."),
                "kind" to str("code (default) or markdown."),
            )),
        ),
        spec(
            "math_python_set_cell_code", "Python", "Set notebook cell code",
            "Set the source of an existing notebook cell by id, or the last cell when id is omitted.",
            schema(mapOf("cell_id" to str("Cell id."), "code" to str("New cell source.")), listOf("code")),
        ),
        spec(
            "math_python_run_cell", "Python", "Run Python cell",
            "Add or update a Python cell and execute it in this note's notebook. Use this for plotting: run matplotlib code and set place_image=true to insert generated figures into the note/canvas. Set place_tables=true to insert table outputs too.",
            schema(mapOf(
                "code" to str("Python code to run. If omitted with cell_id, reruns that cell."),
                "cell_id" to str("Existing cell id to update and run (optional)."),
                "place_image" to bool("Insert image outputs into the active note/canvas."),
                "place_tables" to bool("Insert table outputs into the active note/canvas."),
            )),
        ),
        spec(
            "math_python_run_all", "Python", "Run all Python cells",
            "Run every code cell in this note's notebook in order.",
            schema(mapOf(
                "place_image" to bool("Insert all image outputs into the note/canvas."),
                "place_tables" to bool("Insert all table outputs into the note/canvas."),
            )),
        ),
        spec(
            "math_python_restart", "Python", "Restart notebook kernel",
            "Restart this note's Python kernel (clear namespace, keep files and cells).",
            schema(emptyMap()),
        ),
        spec(
            "math_python_interrupt", "Python", "Interrupt Python execution",
            "Cancel queued and running Python cells for this note.",
            schema(emptyMap()),
        ),
        spec(
            "math_python_clear_outputs", "Python", "Clear notebook outputs",
            "Clear cached outputs of every cell in this note's notebook.",
            schema(emptyMap()),
        ),
        spec(
            "math_python_read_notebook", "Python", "Read Python notebook",
            "Read this note's notebook cells and summaries of their outputs.",
            schema(emptyMap()),
        ),

        // Interactive HTML animations
        spec(
            "math_html_insert_animation", "HTML", "Insert HTML animation",
            "Create a self-contained animated HTML page (one .html file with inline CSS/JavaScript/SVG/canvas) and insert it into the active paged note using the Interactive HTML page tool. The page runs in the sandboxed offline HTML page host with no network access and no JavaScript bridge. Provide the complete HTML markup in html; external URLs/scripts will not load. The new page becomes active and is persisted in the note archive. Fails on the infinite canvas, where interactive HTML pages are not supported.",
            schema(mapOf(
                "title" to str("Short page title shown in the HTML page header and thumbnails (optional, default HTML Animation)."),
                "html" to str("Complete self-contained HTML document with inline CSS/JS for the animation. Max 512 KB; do not rely on external files or network."),
                "after_page" to num("Optional 1-based page number to insert after; 0 inserts at the beginning; omit to append at the end."),
            ), listOf("html")),
            targetable = false,
        ),

        // Mermaid diagrams
        spec(
            "math_mermaid_create_diagram", "Mermaid", "Create Mermaid diagram",
            "Render complete Mermaid diagram source offline with the bundled Mermaid engine and place it as a normal editable diagram image on the active note page or infinite canvas, exactly like the Mermaid code editor. Supports flowcharts, sequence, class, state, ER, Gantt, pie, journey, timeline and mindmap diagrams. The image carries its source/theme so the user can later select it and choose Edit Mermaid code. Set replace_selected=true to update the currently selected Mermaid diagram instead of inserting a new image. Does not create a Math Studio instance.",
            schema(mapOf(
                "source" to str("Complete Mermaid diagram source (for example 'flowchart TD\n  A --> B'). Markdown code fences are stripped automatically. Max " + MermaidPng.MAX_SOURCE_CHARS + " characters."),
                "theme" to str("Visual theme: default, neutral, dark, forest or base (default default)."),
                "replace_selected" to bool("Replace the currently selected Mermaid diagram with this source instead of inserting a new image (default false)."),
            ), listOf("source")),
            targetable = false,
        ),

        // Lean 4 proof studio
        spec(
            "math_lean_list_projects", "Lean 4", "List Lean projects",
            "List the Lean 4 projects stored in the current note (id, name, files, active_file, status, toolchain, server_url, cached goal).",
            schema(emptyMap()),
            targetable = false,
        ),
        spec(
            "math_lean_open_project", "Lean 4", "Open Lean project",
            "Open the floating Lean 4 studio on a project by project_id (or name), or on the latest/new project when omitted.",
            schema(mapOf("project_id" to str("Project id or project name; omit for the latest project."))),
            targetable = false,
        ),
        spec(
            "math_lean_create_project", "Lean 4", "Create Lean project",
            "Create a new Lean 4 Studio project with .lean source, place its coloured proof icon on the active page or infinite canvas, and open it in the floating studio (unless open_studio=false). Use math_lean_create_proof when the user asked you to prove or formalize a specific statement.",
            schema(mapOf(
                "name" to str("Short display name for the project and proof icon."),
                "title" to str("Alias for name: a short descriptive display title for the project/icon."),
                "file" to str("Optional entry .lean file name, e.g. Main.lean."),
                "source" to str("Initial Lean 4 source code; Core/Std only for the bundled offline runtime."),
                "color" to str("Optional icon colour: blue, green, purple, teal, red, amber, orange, index 0-6 or #RRGGBB."),
                "toolchain" to str("Optional lean-toolchain value, e.g. leanprover/lean4:v4.37.1."),
                "server_url" to str("Optional Lean LSP WebSocket endpoint (wss://... or ws://localhost...)."),
                "open_studio" to bool("Open the floating Lean 4 studio after creating the icon/project (default true)."),
            )),
            targetable = false,
        ),
        spec(
            "math_lean_create_proof", "Lean 4", "Create Lean 4 proof project",
            "Create a Lean 4 Studio proof project for the user's requested theorem/statement: creates the project, an entry .lean file containing the supplied source, and a coloured Lean 4 proof icon on the active note page or infinite canvas, then opens the floating studio (unless open_studio=false). Use this when the user asks you to prove or formalize something. Provide a concise descriptive title and complete Lean 4 source (Core/Std only unless a remote server_url is configured); the bundled offline runtime checks the proof and updates the icon/Infoview live when available. Never claim the proof is Verified unless the returned/updated status says verified.",
            schema(mapOf(
                "title" to str("Short descriptive display title for the proof icon and project, e.g. 'Sum of squares formula'."),
                "source" to str("Complete Lean 4 .lean source for the requested proof (theorem/lemma/example/def). Core/Std only for the bundled runtime; max 200,000 chars."),
                "file" to str("Optional entry file name, e.g. Main.lean; defaults from the theorem name or title."),
                "color" to str("Optional icon colour: blue, green, purple, teal, red, amber, orange, index 0-6 or #RRGGBB."),
                "toolchain" to str("Optional lean-toolchain value; defaults to leanprover/lean4:v4.37.1."),
                "server_url" to str("Optional remote Lean LSP WebSocket endpoint for Mathlib/heavy checks (wss://... or ws://localhost...). Omit for the built-in offline runtime."),
                "open_studio" to bool("Open the floating Lean 4 studio after creating the proof icon/project (default true)."),
            ), listOf("title", "source")),
            targetable = false,
        ),
        spec(
            "math_lean_get_source", "Lean 4", "Read Lean source",
            "Read a Lean project's active (or named) .lean file source, file list, verification status, cached goal and server URL.",
            schema(mapOf(
                "project_id" to str("Project id or name; omit to use the active/latest project."),
                "file" to str("Optional file name; omit for the active file."),
            )),
            targetable = false,
        ),
        spec(
            "math_lean_set_source", "Lean 4", "Set Lean source",
            "Replace or append to a Lean project's .lean file source. Persists in the note archive and refreshes the anchor status.",
            schema(mapOf(
                "project_id" to str("Project id or name; omit for the active/latest project."),
                "file" to str("Optional file name; omit for the active file."),
                "source" to str("Lean 4 source text."),
                "append" to bool("Append to existing source instead of replacing it."),
            ), listOf("source")),
            targetable = false,
        ),
        spec(
            "math_lean_add_file", "Lean 4", "Add Lean file",
            "Add another .lean file to a Lean project.",
            schema(mapOf(
                "project_id" to str("Project id or name; omit for the active/latest project."),
                "name" to str("File name, e.g. Lemma.lean."),
                "source" to str("Optional initial source."),
            ), listOf("name")),
            targetable = false,
        ),
        spec(
            "math_lean_set_server", "Lean 4", "Configure Lean LSP server",
            "Set or clear the remote Lean 4 LSP WebSocket bridge URL for a project. Remote servers require wss:// (ws:// is only allowed for localhost).",
            schema(mapOf(
                "project_id" to str("Project id or name; omit for the active/latest project."),
                "server_url" to str("WebSocket URL, or empty/blank to clear."),
            ), listOf("server_url")),
            targetable = false,
        ),
        spec(
            "math_lean_check", "Lean 4", "Check Lean proof",
            "Check a Lean file: reports local sorry/error status and cached live infoview goal, and opens the studio to attach a configured live LSP bridge. Honest result: offline checking cannot claim full Lean verification without a connected server.",
            schema(mapOf(
                "project_id" to str("Project id or name; omit for the active/latest project."),
                "file" to str("Optional file name."),
            )),
            targetable = false,
        ),
        spec(
            "math_lean_insert_markdown", "Lean 4", "Insert Lean theorem Markdown",
            "Insert a Lean project's theorem/definition as a linked Markdown + LaTeX equation block on the active note page.",
            schema(mapOf(
                "project_id" to str("Project id or name; omit for the active/latest project."),
                "file" to str("Optional file name."),
            )),
            targetable = false,
        ),
        spec(
            "math_lean_insert_snapshot", "Lean 4", "Insert Lean proof snapshot",
            "Insert a syntax-highlighted proof snippet or Infoview goal state as a linked image for stylus annotation.",
            schema(mapOf(
                "project_id" to str("Project id or name; omit for the active/latest project."),
                "file" to str("Optional file name."),
                "goal" to bool("Use the cached Infoview goal instead of the proof source (default false)."),
            )),
            targetable = false,
        ),
        spec(
            "math_lean_update_canvas", "Lean 4", "Update linked Lean blocks",
            "Regenerate canvas Markdown blocks linked to the Lean project after source edits.",
            schema(mapOf("project_id" to str("Project id or name; omit for the active/latest project."))),
            targetable = false,
        ),
        spec(
            "math_lean_close_studio", "Lean 4", "Close Lean studio",
            "Close the floating Lean studio window and tear down its LSP connection.",
            schema(emptyMap()),
            targetable = false,
        ),

        // Instances / workspace persistence
        spec(
            "math_studio_create_instance", "Math Studio", "Create Math Studio instance",
            "Create a NEW named Math Studio instance and place its button on the active note/canvas. " +
                "This is the default way to start LLM/VLM Math Studio work: choose a short descriptive name " +
                "from the user's task (for example 'Projectile Motion', 'Sine Wave Plot' or 'Matrix Determinant'), " +
                "call this first, then pass the returned instance_id to every related Math Studio tool " +
                "(or omit it to reuse this request's instance). Every calculation, graph, matrix, data series " +
                "and Python cell/output is saved inside this instance and the note, exactly as if the user had done it.",
            schema(mapOf(
                "name" to str("Short descriptive name for the Math Studio instance, e.g. 'Projectile Motion'."),
                "color" to str("Optional palette color: blue, green, red, yellow, purple, orange or index 0-5."),
                "tab" to str("Optional opening tab: CALCULATOR, SOLVER, GRAPH_2D, GRAPH_3D, FIELDS, CALCULUS, DATA, MATRIX, PYTHON, SYMBOLIC, UNITS or CATALOG."),
            ), listOf("name")),
            targetable = false,
        ),
        spec(
            "math_studio_list_instances", "Math Studio", "List Math Studio instances",
            "List the Math Studio instance buttons already placed on the active note/canvas with their instance_id, name and saved tab.",
            schema(emptyMap()),
            targetable = false,
        ),

        // Catalog / navigation
        spec(
            "math_catalog_search", "Catalog", "Search math catalogue",
            "Search the Math Studio catalogue of functions and constants.",
            schema(mapOf("query" to str("Search text, e.g. sin, pi, determinant.")), listOf("query")),
            targetable = false,
        ),
        spec(
            "math_studio_open_tab", "Math Studio", "Open Math Studio tab",
            "Switch Math Studio to a tab: CALCULATOR, SOLVER, GRAPH_2D, GRAPH_3D, FIELDS, CALCULUS, DATA, MATRIX, PYTHON, SYMBOLIC, UNITS or CATALOG.",
            schema(mapOf("tab" to str("Tab enum name.")), listOf("tab")),
        ),

    )

    /** Task/agenda tools exposed through the same VLM policy system, listed under the Tasks pane. */
    val taskTools: List<MathStudioToolSpec> = listOf(
        // Tasks / agenda
        spec(
            "create_calendar_event", "Tasks", "Create calendar event",
            "Create a calendar-compatible task/event in the local Calendar and mark it eligible for opt-in Google Calendar sync.",
            schema(
                mapOf(
                    "title" to str("Event title."),
                    "date" to str("Date in YYYY-MM-DD (local timezone)."),
                    "time" to str("Optional start time in HH:MM (24h, local timezone); defaults to 09:00."),
                    "duration" to num("Duration in minutes (default 60)."),
                    "priority" to str("Priority: urgent, high, medium or low."),
                ),
                listOf("title"),
            ),
            targetable = false,
        ),
        spec(
            "create_rich_todo", "Tasks", "Create rich local TODO",
            "Create a rich local-only task with Markdown checklists, internal [[Note]] links and tags. Never sent to Google Calendar.",
            schema(
                mapOf(
                    "title" to str("Task title."),
                    "markdown_body" to str("Markdown body: numbered lists, checkboxes, [[Note]] links, file refs and URLs."),
                    "linked_note_id" to str("Optional stable unique file id of the note whose sidecar metadata stores this TODO."),
                    "due_timestamp" to num("Optional due timestamp (epoch milliseconds; seconds are accepted too)."),
                    "priority" to str("Priority: urgent, high, medium or low."),
                    "tags" to arr("Optional tags."),
                ),
                listOf("title"),
            ),
            targetable = false,
        ),
        spec(
            "query_todos", "Tasks", "Query tasks",
            "Query tasks by scope (all, global, file), date range, note id and optional completed flag. Locked encrypted-folder tasks are never returned.",
            schema(
                mapOf(
                    "scope" to str("Optional scope: all, global or file."),
                    "date_range" to JSONObject()
                        .put("type", "object")
                        .put("description", "Optional range with from/to epoch milliseconds or ISO/YYYY-MM-DD dates.")
                        .put("properties", JSONObject().put("from", str("Range start.")).put("to", str("Range end."))),
                    "note_id" to str("Optional linked note unique id."),
                    "completed" to bool("Optional completion filter."),
                ),
            ),
            targetable = false,
        ),
        spec(
            "update_todo_status", "Tasks", "Update task status",
            "Mark a task completed or incomplete by task_id. Linked note metadata (or its locked-vault queue) is updated, and calendar-synced tasks sync onward.",
            schema(
                mapOf(
                    "task_id" to str("Task id returned by create/query tools."),
                    "completed" to bool("True to mark done, false to reopen."),
                ),
                listOf("task_id", "completed"),
            ),
            targetable = false,
        ),

    )

    private val byName = (all + taskTools).associateBy { it.name }
    fun find(name: String): MathStudioToolSpec? = byName[name]
    fun vlmTools(): List<com.xnotes.platform.VlmTool> = (all + taskTools).map { it.toVlmTool() }
    fun panes(): List<String> = (all + taskTools).map { it.pane }.distinct()
    fun specsForPane(pane: String): List<MathStudioToolSpec> = (all + taskTools).filter { it.pane == pane }
    fun policy(prefs: Preferences, name: String): String =
        prefs.vlmToolPolicies[name]?.takeIf { it == VLM_POLICY_ALLOW || it == VLM_POLICY_DENY || it == VLM_POLICY_ASK }
            ?: VLM_POLICY_ASK
}

internal data class MathStudioCallbacks(
    val insertImage: (ByteArray) -> Boolean = { false },
    val insertMath: (String) -> Boolean = { false },
    val placePython: (PythonOutput) -> Boolean = { false },
    val placeMatrix: (MatrixEvalValue, Boolean) -> Boolean = { _, _ -> false },
    val selectTab: (String) -> Unit = {},
    /** Places a new named instance button on the active note/canvas and returns its workspace id. */
    val createInstance: (name: String, colorIndex: Int?) -> String? = { _, _ -> null },
    /** Existing instance buttons on the active note/canvas. */
    val listInstances: () -> List<MathStudioInstanceRef> = { emptyList() },
    /** Bridge to the note's Lean 4 projects for the Lean pane tool API. */
    val lean: LeanToolBridge? = null,
    /** Inserts a self-contained interactive HTML animation page via the HTML insert tool. */
    val insertHtmlAnimation: suspend (title: String, html: String, afterPage: Int?) -> HtmlAnimationInsertResult =
        { _, _, _ -> HtmlAnimationInsertResult(false, error = "HTML page insertion is not available in this context") },
    /** Renders Mermaid source through the bundled engine and inserts or replaces the diagram image. */
    val createMermaidDiagram: suspend (source: String, theme: String, replaceSelected: Boolean) -> MermaidDiagramInsertResult =
        { _, _, _ -> MermaidDiagramInsertResult(false, error = "Mermaid diagrams are not available in this context") },
)

internal class MathStudioStates {
    val calculator = CalculatorState()
    val solver = SolverState()
    val plot2d = Plot2DState()
    val plot3d = Plot3DState()
    val fields = FieldState()
    val calculus = CalculusState()
    val symbolic = SymbolicState()
    val units = UnitState()
    val data = DataState()
    val matrix = MatrixState()
    val python = PythonNotebookState()
}

internal class MathStudioApiContext(
    val calculator: CalculatorState,
    val solver: SolverState,
    val plot2d: Plot2DState,
    val plot3d: Plot3DState,
    val fields: FieldState,
    val calculus: CalculusState,
    val symbolic: SymbolicState,
    val units: UnitState,
    val data: DataState,
    val matrix: MatrixState,
    val python: PythonNotebookState,
    val noteKey: String,
    val noteTitle: String,
    val graphTheme: GraphTheme,
    val tableStyle: com.xnotes.core.text.TableStyle = com.xnotes.core.text.TableStyle(),
    val callbacks: MathStudioCallbacks = MathStudioCallbacks(),
)

internal data class MathStudioToolResult(val payload: JSONObject, val changed: Boolean)

internal class MathStudioLiveHost(
    val ownerKey: String,
    val execute: suspend (String, JSONObject) -> MathStudioToolResult,
    val persist: () -> Unit,
)

/** Connects the running Math Studio Compose screen to the chatbot tool executor. */
internal object MathStudioAutomation {
    @Volatile private var host: MathStudioLiveHost? = null
    fun attach(host: MathStudioLiveHost) { this.host = host }
    fun detach(host: MathStudioLiveHost) { if (this.host === host) this.host = null }
    fun current(): MathStudioLiveHost? = host
}

internal object MathStudioApi {
    private fun ok(vararg pairs: Pair<String, Any?>): JSONObject = JSONObject().also { o -> for ((k, v) in pairs) if (v != null) o.put(k, v) }
    private fun fail(message: String): JSONObject = JSONObject().put("ok", false).put("error", message)
    private fun JSONObject.str(key: String): String? =
        if (!has(key) || isNull(key)) null else optString(key).takeIf { it.isNotBlank() }
    private fun JSONObject.num(key: String): Double? =
        if (!has(key) || isNull(key)) null else optDouble(key, Double.NaN).takeIf { it.isFinite() }
    private fun JSONObject.flag(key: String): Boolean? =
        if (!has(key) || isNull(key)) null else optBoolean(key)
    private fun JSONObject.arr(key: String): JSONArray? = optJSONArray(key)
    private fun JSONObject.strList(key: String): List<String>? {
        val a = optJSONArray(key)
        if (a != null) return List(a.length()) { a.optString(it, "") }.filter { it.isNotBlank() }
        val s = str(key) ?: return null
        return s.split('\n').map { it.trim() }.filter { it.isNotBlank() }
    }
    private fun JSONArray.strList(): List<String> = List(length()) { optString(it, "") }
    private fun JSONArray.rowStrings(): List<List<String>> = List(length()) { i ->
        val row = optJSONArray(i)
        if (row != null) row.strList() else listOf(optString(i, ""))
    }
    private fun enumOrNull(name: String?, values: Array<String>): String? =
        name?.trim()?.uppercase()?.replace('-', '_')?.let { raw -> values.firstOrNull { it == raw } }

    suspend fun execute(name: String, args: JSONObject, ctx: MathStudioApiContext): MathStudioToolResult {
        val spec = MathStudioCatalog.find(name) ?: return MathStudioToolResult(fail("Unknown tool: $name"), false)
        return try {
            when (name) {
                "math_calculator_evaluate" -> calculatorEvaluate(args, ctx)
                "math_calculator_clear" -> { ctx.calculator.clear(); MathStudioToolResult(ok("ok" to true), true) }
                "math_calculator_insert_result" -> calculatorInsert(ctx)
                "math_solver_solve" -> solverSolve(args, ctx)
                "math_solver_insert_result" -> solverInsert(ctx)
                "math_graph2d_configure" -> graph2dConfigure(args, ctx)
                "math_graph2d_insert" -> graph2dInsert(args, ctx)
                "math_graph3d_configure" -> graph3dConfigure(args, ctx)
                "math_graph3d_insert" -> graph3dInsert(args, ctx)
                "math_fields_configure" -> fieldsConfigure(args, ctx)
                "math_fields_insert" -> fieldsInsert(ctx)
                "math_calculus_compute" -> calculusCompute(args, ctx)
                "math_calculus_insert_result" -> calculusInsert(ctx)
                "math_symbolic_compute" -> symbolicCompute(args, ctx)
                "math_symbolic_insert_result" -> symbolicInsert(ctx)
                "math_units_convert" -> unitsConvert(args, ctx)
                "math_data_import_csv" -> dataImport(args, ctx)
                "math_data_configure" -> dataConfigure(args, ctx)
                "math_data_insert" -> dataInsert(ctx)
                "math_matrix_add" -> matrixAdd(args, ctx)
                "math_matrix_set_cells" -> matrixSetCells(args, ctx)
                "math_matrix_evaluate" -> matrixEvaluate(args, ctx)
                "math_matrix_remove" -> matrixRemove(args, ctx)
                "math_matrix_insert_result" -> matrixInsert(args, ctx)
                "math_python_start_engine" -> pythonStart(ctx)
                "math_python_stop_engine" -> pythonStop(ctx)
                "math_python_shutdown_notebook" -> pythonShutdownNotebook(ctx)
                "math_python_add_cell" -> pythonAddCell(args, ctx)
                "math_python_set_cell_code" -> pythonSetCode(args, ctx)
                "math_python_run_cell" -> pythonRunCell(args, ctx)
                "math_python_run_all" -> pythonRunAll(args, ctx)
                "math_python_restart" -> pythonRestart(ctx)
                "math_python_interrupt" -> pythonInterrupt(ctx)
                "math_python_clear_outputs" -> { ctx.python.clearAllOutputs(); MathStudioToolResult(ok("ok" to true), true) }
                "math_python_read_notebook" -> pythonReadNotebook(ctx)
                "math_html_insert_animation" -> htmlInsertAnimation(args, ctx)
                "math_mermaid_create_diagram" -> mermaidCreateDiagram(args, ctx)
                "math_lean_list_projects" -> leanListProjects(ctx)
                "math_lean_open_project" -> leanOpenProject(args, ctx)
                "math_lean_create_project" -> leanCreateProject(args, ctx)
                "math_lean_create_proof" -> leanCreateProof(args, ctx)
                "math_lean_get_source" -> leanGetSource(args, ctx)
                "math_lean_set_source" -> leanSetSource(args, ctx)
                "math_lean_add_file" -> leanAddFile(args, ctx)
                "math_lean_set_server" -> leanSetServer(args, ctx)
                "math_lean_check" -> leanCheck(args, ctx)
                "math_lean_insert_markdown" -> leanInsertMarkdown(args, ctx)
                "math_lean_insert_snapshot" -> leanInsertSnapshot(args, ctx)
                "math_lean_update_canvas" -> leanUpdateCanvas(args, ctx)
                "math_lean_close_studio" -> leanCloseStudio(ctx)
                "math_studio_create_instance" -> studioCreateInstance(args, ctx)
                "math_studio_list_instances" -> studioListInstances(ctx)
                "math_catalog_search" -> catalogSearch(args)
                "math_studio_open_tab" -> studioOpenTab(args, ctx)
                else -> MathStudioToolResult(fail("Tool not implemented: ${spec.name}"), false)
            }
        } catch (t: Throwable) {
            MathStudioToolResult(fail(t.message ?: t.javaClass.simpleName), false)
        }
    }

    private fun calculatorEvaluate(args: JSONObject, ctx: MathStudioApiContext): MathStudioToolResult {
        val expr = args.str("expression") ?: return MathStudioToolResult(fail("Missing expression"), false)
        args.str("angle")?.let { a ->
            val mode = when (a.trim().lowercase()) {
                "degree", "degrees", "deg" -> AngleMode.DEGREES
                "radian", "radians", "rad" -> AngleMode.RADIANS
                else -> null
            }
            if (mode != null) ctx.calculator.angle = mode
        }
        ctx.calculator.input = TextFieldValue(expr.take(2000), TextRange(expr.take(2000).length))
        ctx.calculator.justEvaluated = false
        ctx.calculator.evaluate()
        ctx.callbacks.selectTab("CALCULATOR")
        val payload = ok(
            "ok" to (ctx.calculator.error == null),
            "result" to ctx.calculator.result,
            "error" to ctx.calculator.error,
            "angle" to ctx.calculator.angle.name,
        )
        return MathStudioToolResult(payload, true)
    }

    private fun calculatorInsert(ctx: MathStudioApiContext): MathStudioToolResult {
        val value = ctx.calculator.result.trim()
        if (value.isEmpty()) return MathStudioToolResult(fail("Calculator has no result to insert"), false)
        val ok = ctx.callbacks.insertMath(value)
        return MathStudioToolResult(ok("ok" to ok, "inserted" to value).apply { if (!ok) put("error", "Could not insert result") }, false)
    }

    private fun solverSolve(args: JSONObject, ctx: MathStudioApiContext): MathStudioToolResult {
        val s = ctx.solver
        args.str("input")?.let { val t = it.take(4000); s.input = TextFieldValue(t, TextRange(t.length)) }
        args.str("op")?.let { raw ->
            val alias = when (raw.trim().lowercase()) {
                "evaluate", "=" -> "EVALUATE"
                "simplify" -> "SIMPLIFY"
                "derivative", "d/dx" -> "DERIVATIVE"
                "integral", "∫ dx", "indefinite" -> "INTEGRAL"
                "definite", "∫ₐᵇ" -> "DEFINITE"
                "deriv_at", "f′(at)", "derivative_at" -> "DERIV_AT"
                "limit", "lim" -> "LIMIT"
                "taylor" -> "TAYLOR"
                "solve" -> "SOLVE"
                "ode" -> "ODE"
                "montecarlo", "monte_carlo", "monte carlo" -> "MONTECARLO"
                else -> raw
            }
            enumOrNull(alias, SolverOp.entries.map { it.name }.toTypedArray())?.let { s.op = SolverOp.valueOf(it) }
        }
        args.str("variable")?.let { s.variable = it.take(40) }
        args.str("at")?.let { s.at = it.take(120) }
        args.str("from")?.let { s.from = it.take(120) }
        args.str("to")?.let { s.to = it.take(120) }
        args.str("order")?.let { s.order = it.take(12) }
        args.str("y0")?.let { s.y0 = it.take(120) }
        args.str("ode_method")?.let { s.odeMethod = it }
        enumOrNull(args.str("method"), SolverMethod.entries.map { it.name }.toTypedArray())?.let { s.method = SolverMethod.valueOf(it) }
        args.str("samples")?.let { s.samples = it.take(20) }
        args.str("seed")?.let { s.seed = it.take(20) }
        if (s.input.text.isBlank()) return MathStudioToolResult(fail("Missing input"), false)
        runSolver(s)
        ctx.callbacks.selectTab("SOLVER")
        val payload = ok(
            "ok" to (s.error == null),
            "operation" to s.op.name,
            "result" to s.result,
            "detail" to s.detail,
            "latex" to s.latex,
            "error" to s.error,
        )
        return MathStudioToolResult(payload, true)
    }

    private fun solverInsert(ctx: MathStudioApiContext): MathStudioToolResult {
        val latex = ctx.solver.insertLatex.ifBlank { ctx.solver.latex.orEmpty() }.ifBlank { ctx.solver.result }.trim()
        if (latex.isEmpty()) return MathStudioToolResult(fail("Solver has no result to insert"), false)
        val ok = ctx.callbacks.insertMath(latex)
        return MathStudioToolResult(ok("ok" to ok, "inserted" to latex).apply { if (!ok) put("error", "Could not insert result") }, false)
    }

    private fun applyGraph2dConfig(args: JSONObject, ctx: MathStudioApiContext) {
        val s = ctx.plot2d
        if (args.flag("reset_view") == true) s.resetView()
        args.str("mode")?.let { raw ->
            val mode = enumOrNull(raw, Plot2DMode.entries.map { it.name }.toTypedArray()) ?: return@let
            s.mode = Plot2DMode.valueOf(mode)
        }
        args.strList("expressions")?.let { list ->
            s.expressions = list.take(6).map { e ->
                val head = Regex("^\\s*(?:y|r|f\\s*\\([^)]*\\))\\s*=(.+)$", RegexOption.DOT_MATCHES_ALL).matchEntire(e)
                MathEntry(head?.groupValues?.get(1)?.trim()?.ifEmpty { e } ?: e)
            }
            if (s.mode == Plot2DMode.IMPLICIT && s.implicitList.isEmpty()) s.mode = Plot2DMode.CARTESIAN
        }
        args.strList("implicit")?.let { list -> s.implicitList = list.take(6).map { MathEntry(it) } }
        val px = args.strList("param_x")
        val py = args.strList("param_y")
        if (px != null || py != null) {
            val n = max(px?.size ?: 0, py?.size ?: 0).coerceAtMost(6)
            s.paramCurves = List(n) { i -> ParamCurve2D(px?.getOrNull(i).orEmpty(), py?.getOrNull(i).orEmpty()) }
        }
        args.str("complex")?.let { s.complex = it.take(1000) }
        args.str("polar_turns")?.let { s.polarTurns = it.take(12) }
        args.num("x_min")?.let { s.xMin = it }
        args.num("x_max")?.let { s.xMax = it }
        args.num("y_min")?.let { s.yMin = it }
        args.num("y_max")?.let { s.yMax = it }
        args.flag("grid")?.let { s.showGrid = it }
    }

    private fun graph2dConfigure(args: JSONObject, ctx: MathStudioApiContext): MathStudioToolResult {
        applyGraph2dConfig(args, ctx)
        ctx.callbacks.selectTab("GRAPH_2D")
        val s = ctx.plot2d
        val payload = ok(
            "ok" to true,
            "mode" to s.mode.name,
            "expressions" to JSONArray(s.expressions.map { it.text }),
            "implicit" to JSONArray(s.implicitList.map { it.text }),
            "x_min" to s.xMin, "x_max" to s.xMax, "y_min" to s.yMin, "y_max" to s.yMax,
            "grid" to s.showGrid,
        )
        return MathStudioToolResult(payload, true)
    }

    private suspend fun graph2dInsert(args: JSONObject, ctx: MathStudioApiContext): MathStudioToolResult {
        applyGraph2dConfig(args, ctx)
        val s = ctx.plot2d
        val snap = s.snapshot()
        val colorSeries = ctx.graphTheme.series
        fun colorAt(i: Int, custom: Int?) = custom ?: colorSeries.getOrElse(i) { colorSeries[i % colorSeries.size] }
        val legend = buildList {
            when (snap.mode) {
                Plot2DMode.CARTESIAN -> snap.expressions.filter { it.visible }.forEachIndexed { i, e -> add(ExportLegend("y=${e.text}", colorAt(i, e.colorArgb))) }
                Plot2DMode.POLAR -> snap.expressions.filter { it.visible }.forEachIndexed { i, e -> add(ExportLegend("r=${e.text}", colorAt(i, e.colorArgb))) }
                Plot2DMode.PARAMETRIC -> snap.paramCurves.filter { it.visible }.forEachIndexed { i, e -> add(ExportLegend("(${e.x}, ${e.y})", colorAt(i, e.colorArgb))) }
                Plot2DMode.IMPLICIT -> snap.implicitList.filter { it.visible }.forEachIndexed { i, e -> add(ExportLegend(e.text, colorAt(i, e.colorArgb))) }
                Plot2DMode.COMPLEX -> if (snap.complex.isNotBlank()) add(ExportLegend("f(z)=${snap.complex}", ctx.graphTheme.accent))
            }
        }
        val bytes = withContext(Dispatchers.Default) { exportPlot2D(snap, ctx.graphTheme, "Graph 2D", legend) }
        if (bytes == null) return MathStudioToolResult(fail("Could not build the 2D graph image"), true)
        val placed = withContext(Dispatchers.Main) { ctx.callbacks.insertImage(bytes) }
        ctx.callbacks.selectTab("GRAPH_2D")
        return MathStudioToolResult(ok("ok" to placed, "inserted" to placed, "mode" to s.mode.name).apply { if (!placed) put("error", "Could not insert image") }, true)
    }

    private fun applyGraph3dConfig(args: JSONObject, ctx: MathStudioApiContext) {
        val s = ctx.plot3d
        args.str("mode")?.let { raw ->
            enumOrNull(raw, SurfaceMode.entries.map { it.name }.toTypedArray())?.let { s.mode = SurfaceMode.valueOf(it) }
        }
        args.strList("expressions")?.let { list ->
            val entries = list.take(4).map { e ->
                val head = Regex("^\\s*z\\s*=(.+)$", RegexOption.DOT_MATCHES_ALL).matchEntire(e)
                MathEntry(head?.groupValues?.get(1)?.trim()?.ifEmpty { e } ?: e)
            }
            when (s.mode) {
                SurfaceMode.CARTESIAN -> s.cartesianList = entries
                SurfaceMode.CYLINDRICAL -> s.cylList = entries
                SurfaceMode.SPHERICAL -> s.sphList = entries
                SurfaceMode.IMPLICIT -> s.implicitList = entries
                else -> s.cartesianList = entries
            }
        }
        val px = args.strList("param_x"); val py = args.strList("param_y"); val pz = args.strList("param_z")
        if (px != null || py != null || pz != null) {
            val n = max(px?.size ?: 0, max(py?.size ?: 0, pz?.size ?: 0)).coerceAtMost(4)
            s.paramList = List(n) { i -> Param3D(px?.getOrNull(i).orEmpty(), py?.getOrNull(i).orEmpty(), pz?.getOrNull(i).orEmpty()) }
        }
        args.str("complex")?.let { s.complexExpression = it.take(1000) }
        args.str("component")?.let { raw ->
            enumOrNull(raw, ComplexComponent.entries.map { it.name }.toTypedArray())?.let { s.component = ComplexComponent.valueOf(it) }
        }
        args.num("x_min")?.let { s.xMin = it }
        args.num("x_max")?.let { s.xMax = it }
        args.num("y_min")?.let { s.yMin = it }
        args.num("y_max")?.let { s.yMax = it }
        args.num("z_min")?.let { s.zMin = it }
        args.num("z_max")?.let { s.zMax = it }
        args.flag("grid")?.let { s.showGrid = it }
        args.flag("lock_domain")?.let { s.lockDomain = it }
        args.num("resolution")?.let { s.resolution = it.toFloat().coerceIn(8f, 96f) }
    }

    private fun graph3dConfigure(args: JSONObject, ctx: MathStudioApiContext): MathStudioToolResult {
        applyGraph3dConfig(args, ctx)
        ctx.callbacks.selectTab("GRAPH_3D")
        val s = ctx.plot3d
        val payload = ok(
            "ok" to true,
            "mode" to s.mode.name,
            "expressions" to JSONArray(when (s.mode) {
                SurfaceMode.CARTESIAN -> s.cartesianList.map { it.text }
                SurfaceMode.CYLINDRICAL -> s.cylList.map { it.text }
                SurfaceMode.SPHERICAL -> s.sphList.map { it.text }
                SurfaceMode.IMPLICIT -> s.implicitList.map { it.text }
                SurfaceMode.PARAMETRIC -> s.paramList.map { "(${it.x}, ${it.y}, ${it.z})" }
                SurfaceMode.COMPLEX -> listOf(s.complexExpression)
            }),
            "x_min" to s.xMin, "x_max" to s.xMax, "y_min" to s.yMin, "y_max" to s.yMax, "z_min" to s.zMin, "z_max" to s.zMax,
        )
        return MathStudioToolResult(payload, true)
    }

    private suspend fun graph3dInsert(args: JSONObject, ctx: MathStudioApiContext): MathStudioToolResult {
        applyGraph3dConfig(args, ctx)
        val s = ctx.plot3d
        val snap = buildSnap(s)
        val componentLabel = if (s.mode == SurfaceMode.COMPLEX) s.component.name else ""
        val bytes = withContext(Dispatchers.Default) { exportSurface(snap, ctx.graphTheme, "Graph 3D", "Height", componentLabel) }
        if (bytes == null) return MathStudioToolResult(fail("Could not build the 3D graph image"), true)
        val placed = withContext(Dispatchers.Main) { ctx.callbacks.insertImage(bytes) }
        ctx.callbacks.selectTab("GRAPH_3D")
        return MathStudioToolResult(ok("ok" to placed, "inserted" to placed, "mode" to s.mode.name).apply { if (!placed) put("error", "Could not insert image") }, true)
    }

    private fun applyFieldsConfig(args: JSONObject, ctx: MathStudioApiContext) {
        val f = ctx.fields
        args.str("mode")?.let { raw ->
            enumOrNull(raw, FieldMode.entries.map { it.name }.toTypedArray())?.let { f.mode = FieldMode.valueOf(it) }
        }
        args.strList("scalar2")?.let { list -> f.scalar2List = list.take(4).map { MathEntry(it) } }
        args.strList("scalar3")?.let { list -> f.scalar3List = list.take(4).map { MathEntry(it) } }
        args.arr("vector2")?.let { a ->
            f.vector2List = List(a.length().coerceAtMost(4)) { i ->
                val row = a.optJSONArray(i)
                if (row != null) Vec2Field(row.optString(0, ""), row.optString(1, ""))
                else {
                    val o = a.optJSONObject(i)
                    Vec2Field(o?.optString("p", "").orEmpty(), o?.optString("q", "").orEmpty())
                }
            }
        }
        args.arr("vector3")?.let { a ->
            f.vector3List = List(a.length().coerceAtMost(4)) { i ->
                val row = a.optJSONArray(i)
                if (row != null) Vec3Field(row.optString(0, ""), row.optString(1, ""), row.optString(2, ""))
                else {
                    val o = a.optJSONObject(i)
                    Vec3Field(o?.optString("p", "").orEmpty(), o?.optString("q", "").orEmpty(), o?.optString("r", "").orEmpty())
                }
            }
        }
        args.str("x_range")?.let { f.xRange = it.take(20) }
        args.str("y_range")?.let { f.yRange = it.take(20) }
        args.str("z_range")?.let { f.zRange = it.take(20) }
        args.str("center_x")?.let { f.centerX = it.take(20) }
        args.str("center_y")?.let { f.centerY = it.take(20) }
        args.str("center_z")?.let { f.centerZ = it.take(20) }
        args.num("density")?.let { f.density = it.toFloat().coerceIn(4f, 24f) }
        args.num("level")?.let { f.level = it.toFloat().coerceIn(0.02f, 0.98f) }
        args.str("palette")?.let { raw -> enumOrNull(raw, FieldPalette.entries.map { it.name }.toTypedArray())?.let { f.palette = FieldPalette.valueOf(it) } }
        args.flag("grid")?.let { f.showGrid = it }
        args.flag("color_by_value")?.let { f.colorByValue = it }
    }

    private fun fieldsConfigure(args: JSONObject, ctx: MathStudioApiContext): MathStudioToolResult {
        applyFieldsConfig(args, ctx)
        ctx.callbacks.selectTab("FIELDS")
        val f = ctx.fields
        return MathStudioToolResult(ok("ok" to true, "mode" to f.mode.name, "has_content" to f.hasContent()), true)
    }

    private suspend fun fieldsInsert(ctx: MathStudioApiContext): MathStudioToolResult {
        val f = ctx.fields
        val snap = f.snapshot()
        val bytes = withContext(Dispatchers.Default) { exportField(snap, ctx.graphTheme, "Fields", "Magnitude", "Value") }
        if (bytes == null) return MathStudioToolResult(fail("Could not build the fields image"), true)
        val placed = withContext(Dispatchers.Main) { ctx.callbacks.insertImage(bytes) }
        ctx.callbacks.selectTab("FIELDS")
        return MathStudioToolResult(ok("ok" to placed, "inserted" to placed).apply { if (!placed) put("error", "Could not insert image") }, true)
    }

    private fun calculusCompute(args: JSONObject, ctx: MathStudioApiContext): MathStudioToolResult {
        val c = ctx.calculus
        args.str("tool")?.let { raw ->
            enumOrNull(raw, CalculusTool.entries.map { it.name }.toTypedArray())?.let { c.tool = CalculusTool.valueOf(it) }
        }
        args.str("expression")?.let { c.expression = it.take(2000); c.seriesExpression = it.take(2000) }
        args.str("variable")?.let { c.variable = it.take(40) }
        args.str("at")?.let { c.at = it.take(120) }
        args.str("order")?.let { c.order = it.take(12) }
        args.str("a")?.let { c.a = it.take(120) }
        args.str("b")?.let { c.b = it.take(120) }
        args.str("method")?.let { c.method = it.take(40) }
        args.str("ode_expression")?.let { c.odeExpression = it.take(2000) }
        args.str("x0")?.let { c.x0 = it.take(120) }
        args.str("y0")?.let { c.y0 = it.take(120) }
        args.str("x1")?.let { c.x1 = it.take(120) }
        args.str("steps")?.let { c.steps = it.take(12) }
        args.str("ode_method")?.let { c.odeMethod = it.take(40) }
        args.str("root_a")?.let { c.rootA = it.take(120) }
        args.str("root_b")?.let { c.rootB = it.take(120) }
        args.str("guess")?.let { c.guess = it.take(120) }
        args.str("root_method")?.let { c.rootMethod = it.take(40) }
        args.str("series_expression")?.let { c.seriesExpression = it.take(2000) }
        args.str("series_from")?.let { c.seriesFrom = it.take(20) }
        args.str("series_to")?.let { c.seriesTo = it.take(20) }
        c.error = null
        c.points = emptyList()
        runCatching {
            val expr = ExpressionParser.parse(c.expression)
            val v = c.variable.trim().ifEmpty { "x" }
            when (c.tool) {
                CalculusTool.DERIVATIVE -> {
                    val x = c.at.toDouble(); val order = c.order.toIntOrNull()?.coerceIn(0, 12) ?: 1
                    val d = com.xnotes.math.Numerical.derivative({ t -> Evaluator.real(expr, v, t) }, x, order)
                    c.title = "d^$order/d$v^$order"; c.result = com.xnotes.math.Numbers.format(d)
                    c.detail = "at $v = ${com.xnotes.math.Numbers.format(x)}  ·  central difference order $order"
                }
                CalculusTool.INTEGRAL -> {
                    val a = c.a.toDouble(); val b = c.b.toDouble()
                    val f: (Double) -> Double = { t -> Evaluator.real(expr, v, t) }
                    val q = when (c.method) {
                        "gauss" -> com.xnotes.math.Numerical.gaussLegendre(f, a, b)
                        "romberg" -> com.xnotes.math.Numerical.romberg(f, a, b)
                        else -> com.xnotes.math.Numerical.adaptiveSimpson(f, a, b)
                    }
                    c.title = "∫ f d$v"; c.result = com.xnotes.math.Numbers.format(q.value)
                    c.detail = "error ≈ ${com.xnotes.math.Numbers.format(q.error)}  ·  ${q.evaluations} evaluations"
                }
                CalculusTool.ODE -> {
                    val x0 = c.x0.toDouble(); val y0 = c.y0.toDouble(); val x1 = c.x1.toDouble()
                    val steps = c.steps.toIntOrNull()?.coerceIn(10, 20_000) ?: 400
                    val method = OdeMethod.entries.firstOrNull { it.name == c.odeMethod } ?: OdeMethod.RK45
                    val points = com.xnotes.math.Numerical.solveOde({ x, y -> Evaluator.real(expr, mapOf("x" to x, "y" to y)) }, x0, y0, x1, steps, method)
                    val last = points.last()
                    c.title = "y(${com.xnotes.math.Numbers.format(last.x)})"
                    c.result = com.xnotes.math.Numbers.format(last.y)
                    c.detail = "${points.size} points  ·  ${method.name}"
                    c.points = points
                }
                CalculusTool.ROOT -> {
                    val f: (Double) -> Double = { x -> Evaluator.real(expr, "x", x) }
                    val r = when (c.rootMethod) {
                        "newton" -> com.xnotes.math.Numerical.newton(f, c.guess.toDouble())
                        "secant" -> com.xnotes.math.Numerical.secant(f, c.rootA.toDouble(), c.rootB.toDouble())
                        else -> com.xnotes.math.Numerical.bisection(f, c.rootA.toDouble(), c.rootB.toDouble())
                    }
                    c.title = "Root"; c.result = if (r.converged) com.xnotes.math.Numbers.format(r.root) else "No convergence"
                    c.detail = "${r.iterations} iterations  ·  residual ${com.xnotes.math.Numbers.format(r.residual)}"
                    if (!r.converged) c.error = "No convergence"
                }
                CalculusTool.LIMIT -> {
                    val at = c.at.toDouble()
                    val value = Symbolic.limit(expr, v, at)
                    c.title = "lim $v→${com.xnotes.math.Numbers.format(at)}"
                    c.result = com.xnotes.math.Numbers.format(value)
                    c.detail = if (value.isFinite()) "two-sided numerical limit" else "limit does not settle"
                }
                CalculusTool.SERIES -> {
                    val from = c.seriesFrom.toIntOrNull() ?: 1
                    val to = c.seriesTo.toIntOrNull()?.coerceIn(from, 1_000_000) ?: 60
                    var sum = 0.0; var last = 0.0
                    for (n in from..to) { last = Evaluator.real(ExpressionParser.parse(c.seriesExpression), "n", n.toDouble()); if (last.isFinite()) sum += last }
                    c.title = "Σ a(n), n=$from…$to"; c.result = com.xnotes.math.Numbers.format(sum)
                    c.detail = "last term ${com.xnotes.math.Numbers.format(last)}  ·  ${to - from + 1} terms"
                }
            }
        }.onFailure { c.error = it.message ?: "Could not compute"; c.result = ""; c.points = emptyList() }
        ctx.callbacks.selectTab("CALCULUS")
        return MathStudioToolResult(ok("ok" to (c.error == null), "title" to c.title, "result" to c.result, "detail" to c.detail, "error" to c.error), true)
    }

    private fun calculusInsert(ctx: MathStudioApiContext): MathStudioToolResult {
        val value = ctx.calculus.result.trim()
        if (value.isEmpty()) return MathStudioToolResult(fail("Calculus has no result to insert"), false)
        val placed = ctx.callbacks.insertMath(value)
        return MathStudioToolResult(ok("ok" to placed, "inserted" to value).apply { if (!placed) put("error", "Could not insert result") }, false)
    }

    private fun symbolicCompute(args: JSONObject, ctx: MathStudioApiContext): MathStudioToolResult {
        val s = ctx.symbolic
        args.str("expression")?.let { s.expression = it.take(3000) }
        args.str("variable")?.let { s.variable = it.take(40) }
        args.str("at")?.let { s.at = it.take(120) }
        args.str("order")?.let { s.order = it.take(12) }
        val operation = (args.str("operation") ?: "derivative").lowercase().replace('-', '_').replace(' ', '_')
        val v = s.variable.trim().ifEmpty { "x" }
        runCatching {
            val expr = ExpressionParser.parse(s.expression)
            fun finish(title: String, result: com.xnotes.math.Expr) {
                val text = result.toText()
                if (text.contains("Integral(") || text.contains("D(")) throw IllegalArgumentException("No elementary closed form found")
                s.title = title; s.result = result.toFracText(); s.detail = "simplified symbolic form"; s.latex = result.toFracLatex(); s.error = null
            }
            when (operation) {
                "derivative" -> finish("Derivative", com.xnotes.math.Symbolic.derivative(expr, v))
                "second_derivative" -> finish("Second derivative", com.xnotes.math.Symbolic.derivative(com.xnotes.math.Symbolic.derivative(expr, v), v))
                "integral" -> finish("Integral", com.xnotes.math.Symbolic.integrate(expr, v))
                "simplify" -> finish("Simplify", com.xnotes.math.Symbolic.simplify(expr))
                "expand" -> finish("Expand", com.xnotes.math.Symbolic.expand(expr))
                "taylor" -> {
                    val result = com.xnotes.math.Symbolic.taylor(expr, v, s.at.toDoubleOrNull() ?: 0.0, s.order.toIntOrNull()?.coerceIn(1, 24) ?: 6)
                    val text = result.toText()
                    if (text.contains("Integral(") || text.contains("D(")) throw IllegalArgumentException("No elementary closed form found")
                    s.title = "Taylor"; s.result = result.toFracText(); s.detail = "Taylor expansion"; s.latex = result.toFracLatex(); s.error = null
                }
                "solve" -> {
                    val roots = com.xnotes.math.Symbolic.solve(expr, v) ?: throw IllegalArgumentException("Not a polynomial in $v")
                    s.title = "Solve"; s.result = com.xnotes.math.Symbolic.formatRoots(roots, fractions = true)
                    s.detail = "${roots.size} root(s) in the complex plane"; s.latex = null; s.error = null
                }
                "limit" -> {
                    val value = com.xnotes.math.Symbolic.limit(expr, v, s.at.toDoubleOrNull() ?: 0.0)
                    s.title = "Limit"; s.result = com.xnotes.math.Numbers.format(value); s.detail = "lim $v → ${s.at}"; s.latex = null; s.error = null
                }
                else -> throw IllegalArgumentException("Unknown symbolic operation '$operation'")
            }
        }.onFailure { s.error = it.message ?: "Could not evaluate symbolically"; s.result = ""; s.latex = null }
        ctx.callbacks.selectTab("SYMBOLIC")
        return MathStudioToolResult(ok("ok" to (s.error == null), "title" to s.title, "result" to s.result, "detail" to s.detail, "latex" to s.latex, "error" to s.error), true)
    }

    private fun symbolicInsert(ctx: MathStudioApiContext): MathStudioToolResult {
        val s = ctx.symbolic
        val value = s.latex?.takeIf { it.isNotBlank() } ?: s.result.trim()
        if (value.isEmpty()) return MathStudioToolResult(fail("Symbolic pane has no result to insert"), false)
        val placed = ctx.callbacks.insertMath(value)
        return MathStudioToolResult(ok("ok" to placed, "inserted" to value).apply { if (!placed) put("error", "Could not insert result") }, false)
    }

    private fun unitsConvert(args: JSONObject, ctx: MathStudioApiContext): MathStudioToolResult {
        val u = ctx.units
        val value = args.str("value") ?: return MathStudioToolResult(fail("Missing value"), false)
        val from = args.str("from") ?: return MathStudioToolResult(fail("Missing from unit"), false)
        val to = args.str("to") ?: return MathStudioToolResult(fail("Missing to unit"), false)
        val categoryName = args.str("category") ?: Units.categories.firstOrNull { c ->
            c.unit(from) != null && c.unit(to) != null
        }?.name ?: Units.categories.firstOrNull { it.name.equals(args.str("category"), ignoreCase = true) }?.name ?: u.category
        val cat = Units.category(categoryName) ?: return MathStudioToolResult(fail("Unknown unit category '$categoryName'"), false)
        val fromUnit = cat.unit(from) ?: return MathStudioToolResult(fail("Unknown unit '$from' in ${cat.name}"), false)
        val toUnit = cat.unit(to) ?: return MathStudioToolResult(fail("Unknown unit '$to' in ${cat.name}"), false)
        val numeric = runCatching { Evaluator.evaluate(ExpressionParser.parse(value)).realValue() }.getOrNull()
            ?: return MathStudioToolResult(fail("Invalid value '$value'"), false)
        val converted = Units.convert(numeric, fromUnit, toUnit)
        u.category = cat.name; u.from = fromUnit.symbol; u.to = toUnit.symbol; u.value = value
        val eq = Units.equivalents(numeric, cat.name, fromUnit.symbol).take(20).map { (unit, v) ->
            JSONObject().put("unit", unit.symbol).put("name", unit.name).put("value", v)
        }
        ctx.callbacks.selectTab("UNITS")
        return MathStudioToolResult(ok(
            "ok" to true, "category" to cat.name, "from" to fromUnit.symbol, "to" to toUnit.symbol,
            "value" to numeric, "result" to converted, "equivalents" to JSONArray(eq),
        ), true)
    }

    private fun applyDataConfig(args: JSONObject, ctx: MathStudioApiContext) {
        val d = ctx.data
        args.str("title")?.let { d.title = it.take(200) }
        args.str("x_label")?.let { d.xLabel = it.take(80) }
        args.str("y_label")?.let { d.yLabel = it.take(80) }
        args.num("x_min")?.let { d.xMin = it }
        args.num("x_max")?.let { d.xMax = it }
        args.num("y_min")?.let { d.yMin = it }
        args.num("y_max")?.let { d.yMax = it }
        args.str("x_scale")?.let { raw -> enumOrNull(raw, DataAxisScale.entries.map { it.name }.toTypedArray())?.let { d.xScale = DataAxisScale.valueOf(it) } }
        args.str("y_scale")?.let { raw -> enumOrNull(raw, DataAxisScale.entries.map { it.name }.toTypedArray())?.let { d.yScale = DataAxisScale.valueOf(it) } }
        args.str("palette")?.let { raw -> enumOrNull(raw, DataPalette.entries.map { it.name }.toTypedArray())?.let { d.palette = DataPalette.valueOf(it) } }
        args.flag("grid")?.let { d.showGrid = it }
        args.flag("show_tangents")?.let { d.showTangents = it }
    }

    private fun dataImport(args: JSONObject, ctx: MathStudioApiContext): MathStudioToolResult {
        val csv = args.str("csv") ?: return MathStudioToolResult(fail("Missing csv"), false)
        val mode = when ((args.str("mode") ?: "").trim().uppercase()) {
            "TABLE", "TABLE_LAYOUT" -> DataImportMode.TABLE
            "XYERR" -> DataImportMode.XYERR
            else -> DataImportMode.PAIRS
        }
        return runCatching {
            val n = ctx.data.importCsv(csv, mode, args.str("name") ?: "Data")
            ctx.callbacks.selectTab("DATA")
            MathStudioToolResult(ok("ok" to true, "series_count" to n, "total_series" to ctx.data.series.size).apply {
                if (n <= 0) put("warning", "No series were imported")
            }, true)
        }.getOrElse { MathStudioToolResult(fail(it.message ?: "CSV import failed"), true) }
    }

    private fun dataConfigure(args: JSONObject, ctx: MathStudioApiContext): MathStudioToolResult {
        applyDataConfig(args, ctx)
        ctx.callbacks.selectTab("DATA")
        return MathStudioToolResult(ok(
            "ok" to true, "title" to ctx.data.title, "x_label" to ctx.data.xLabel, "y_label" to ctx.data.yLabel,
            "x_scale" to ctx.data.xScale.name, "y_scale" to ctx.data.yScale.name, "palette" to ctx.data.palette.name,
        ), true)
    }

    private suspend fun dataInsert(ctx: MathStudioApiContext): MathStudioToolResult {
        val d = ctx.data
        val snap = d.snapshot()
        val bytes = withContext(Dispatchers.Default) { exportData(snap, ctx.graphTheme, d.title.ifBlank { "Data" }) }
        if (bytes == null) return MathStudioToolResult(fail("Could not build the data chart image"), true)
        val placed = withContext(Dispatchers.Main) { ctx.callbacks.insertImage(bytes) }
        ctx.callbacks.selectTab("DATA")
        return MathStudioToolResult(ok("ok" to placed, "inserted" to placed).apply { if (!placed) put("error", "Could not insert image") }, true)
    }

    private fun matrixAdd(args: JSONObject, ctx: MathStudioApiContext): MathStudioToolResult {
        val name = args.str("name")
        val csv = args.str("csv")
        return runCatching {
            val entry = if (csv != null) {
                ctx.matrix.importCsv(csv).also { if (name != null) ctx.matrix.rename(it, name)?.let { p -> error("Invalid matrix name ($p)") } }
            } else {
                val raw = args.arr("cells") ?: return MathStudioToolResult(fail("Provide cells or csv"), false)
                val rows = raw.rowStrings()
                if (rows.isEmpty()) return MathStudioToolResult(fail("cells cannot be empty"), false)
                val cols = rows.maxOfOrNull { it.size } ?: 0
                if (rows.size > 16 || cols > 16) return MathStudioToolResult(fail("Matrix too large (max 16x16)"), false)
                val grid = rows.map { row -> List(cols) { c -> row.getOrElse(c) { "" }.trim() } }
                val e = ctx.matrix.addMatrix(name, rows.size, cols, grid)
                if (name != null) ctx.matrix.rename(e, name)?.let { p -> error("Invalid matrix name ($p)") }
                e
            }
            ctx.matrix.selectedIndex = ctx.matrix.entries.indexOf(entry).coerceAtLeast(0)
            ctx.callbacks.selectTab("MATRIX")
            MathStudioToolResult(ok("ok" to true, "name" to entry.name, "rows" to entry.rows, "cols" to entry.cols), true)
        }.getOrElse { MathStudioToolResult(fail(it.message ?: "Could not add matrix"), true) }
    }

    private fun matrixSetCells(args: JSONObject, ctx: MathStudioApiContext): MathStudioToolResult {
        val name = args.str("name") ?: return MathStudioToolResult(fail("Missing name"), false)
        val raw = args.arr("cells") ?: return MathStudioToolResult(fail("Missing cells"), false)
        val entry = ctx.matrix.entries.firstOrNull { it.name == name }
            ?: return MathStudioToolResult(fail("Matrix '$name' not found"), false)
        val rows = raw.rowStrings()
        if (rows.size > entry.rows) return MathStudioToolResult(fail("Too many rows for $name (${entry.rows})"), false)
        for (r in rows.indices) for (c in rows[r].indices) if (c < entry.cols) entry.setCell(r, c, rows[r][c])
        ctx.matrix.selectedIndex = ctx.matrix.entries.indexOf(entry).coerceAtLeast(0)
        return MathStudioToolResult(ok("ok" to true, "name" to entry.name, "rows" to entry.rows, "cols" to entry.cols), true)
    }

    private fun matrixEvaluate(args: JSONObject, ctx: MathStudioApiContext): MathStudioToolResult {
        val expr = args.str("expression") ?: return MathStudioToolResult(fail("Missing expression"), false)
        args.flag("fractions")?.let { ctx.matrix.useFractions = it }
        val text = expr.take(2000)
        ctx.matrix.input = TextFieldValue(text, TextRange(text.length))
        ctx.matrix.evaluateNow(text)
        ctx.callbacks.selectTab("MATRIX")
        val result = ctx.matrix.result
        return MathStudioToolResult(ok(
            "ok" to (ctx.matrix.error == null),
            "result" to (result?.toString() ?: ""),
            "error" to ctx.matrix.error,
        ), true)
    }

    private fun matrixRemove(args: JSONObject, ctx: MathStudioApiContext): MathStudioToolResult {
        val name = args.str("name") ?: return MathStudioToolResult(fail("Missing name"), false)
        val entry = ctx.matrix.entries.firstOrNull { it.name == name } ?: return MathStudioToolResult(fail("Matrix '$name' not found"), false)
        ctx.matrix.remove(entry)
        return MathStudioToolResult(ok("ok" to true), true)
    }

    private fun matrixPart(value: MatrixEvalValue, label: String): MatrixEvalValue? = when (value) {
        is MatrixBundle -> value.parts.firstOrNull { it.label.equals(label, ignoreCase = true) }?.value
        else -> null
    }

    private suspend fun matrixInsert(args: JSONObject, ctx: MathStudioApiContext): MathStudioToolResult {
        val matrix = ctx.matrix
        var changed = false
        args.flag("fractions")?.let { if (matrix.useFractions != it) { matrix.useFractions = it; changed = true } }
        args.str("expression")?.let { raw ->
            val text = raw.take(2000)
            matrix.input = TextFieldValue(text, TextRange(text.length))
            matrix.evaluateNow(text)
            changed = true
        }
        if (matrix.error != null) {
            return MathStudioToolResult(fail("Matrix evaluation failed: ${matrix.error}"), changed)
        }
        val root = matrix.result ?: return MathStudioToolResult(fail("Matrix pane has no result to insert"), changed)
        val part = args.str("part")
        val value: MatrixEvalValue = if (part == null) root else (matrixPart(root, part)
            ?: return MathStudioToolResult(fail("Matrix result has no part '$part'"), changed))
        val placed = ctx.callbacks.placeMatrix(value, matrix.useFractions)
        ctx.callbacks.selectTab("MATRIX")
        return MathStudioToolResult(
            ok(
                "ok" to placed,
                "inserted" to placed,
                "result" to MatrixCalc.formatValue(value, matrix.useFractions),
            ).apply { if (!placed) put("error", "Could not place the matrix result") },
            changed,
        )
    }

    private suspend fun pythonStart(ctx: MathStudioApiContext): MathStudioToolResult {
        val dir = ComputeManager.sandboxDirFor(ctx.noteKey).apply { mkdirs() }
        withContext(Dispatchers.Main) {
            ComputeManager.register(ctx.noteKey, ctx.noteTitle, dir.absolutePath, ctx.python.allowBackground)
            ComputeManager.startEngine()
        }
        var state = ComputeManager.engine.value.state
        withContext(Dispatchers.IO) {
            for (i in 0 until 200) {
                state = ComputeManager.engine.value.state
                if (state == PythonEngineState.READY || state == PythonEngineState.RUNNING || state == PythonEngineState.ERROR) break
                delay(100)
            }
        }
        val ok = state == PythonEngineState.READY || state == PythonEngineState.RUNNING
        return MathStudioToolResult(ok("ok" to ok, "state" to state.name, "error" to ComputeManager.engine.value.error.takeIf { !ok }), true)
    }

    private suspend fun pythonStop(ctx: MathStudioApiContext): MathStudioToolResult {
        withContext(Dispatchers.Main) {
            ComputeManager.shutdownAll()
            ctx.python.variables = emptyList()
        }
        return MathStudioToolResult(ok("ok" to true, "state" to "STOPPING"), true)
    }

    private fun pythonShutdownNotebook(ctx: MathStudioApiContext): MathStudioToolResult {
        ComputeManager.shutdownSession(ctx.noteKey)
        ctx.python.variables = emptyList()
        return MathStudioToolResult(ok("ok" to true, "state" to "SHUTDOWN"), true)
    }

    private fun pythonAddCell(args: JSONObject, ctx: MathStudioApiContext): MathStudioToolResult {
        val kind = if (args.str("kind")?.lowercase() == "markdown") com.xnotes.python.KIND_MARKDOWN else com.xnotes.python.KIND_CODE
        val cell = ctx.python.addCell(code = args.str("code")?.take(20000).orEmpty(), kind = kind)
        return MathStudioToolResult(ok("ok" to true, "cell_id" to cell.id, "index" to ctx.python.cellIndex(cell.id), "kind" to cell.kind), true)
    }

    private fun pythonSetCode(args: JSONObject, ctx: MathStudioApiContext): MathStudioToolResult {
        val code = args.str("code") ?: return MathStudioToolResult(fail("Missing code"), false)
        val cell = args.str("cell_id")?.let { ctx.python.cellById(it) } ?: ctx.python.cells.lastOrNull()
            ?: return MathStudioToolResult(fail("Notebook has no cell"), false)
        cell.setCode(code.take(20000))
        return MathStudioToolResult(ok("ok" to true, "cell_id" to cell.id), true)
    }

    private suspend fun pythonRunCell(args: JSONObject, ctx: MathStudioApiContext): MathStudioToolResult {
        val code = args.str("code")
        val cellId = args.str("cell_id")
        val cell = if (cellId != null) {
            val found = ctx.python.cellById(cellId) ?: return MathStudioToolResult(fail("Cell '$cellId' not found"), false)
            if (code != null) found.setCode(code.take(20000))
            found
        } else if (code != null) {
            ctx.python.addCell(code = code.take(20000))
        } else {
            ctx.python.cells.lastOrNull { it.isCode } ?: return MathStudioToolResult(fail("No Python cell to run"), false)
        }
        if (cell.code.isBlank()) return MathStudioToolResult(fail("Python cell is empty"), false)
        val placeImages = args.flag("place_image") ?: false
        val placeTables = args.flag("place_tables") ?: false
        val payload = executePythonCell(ctx, cell, placeImages, placeTables)
        return MathStudioToolResult(payload, true)
    }

    private suspend fun pythonRunAll(args: JSONObject, ctx: MathStudioApiContext): MathStudioToolResult {
        val placeImages = args.flag("place_image") ?: false
        val placeTables = args.flag("place_tables") ?: false
        val results = JSONArray()
        var okAll = true
        for (cell in ctx.python.cells.filter { it.isCode && it.code.isNotBlank() }) {
            val r = executePythonCell(ctx, cell, placeImages, placeTables)
            results.put(r)
            if (!r.optBoolean("ok", false)) { okAll = false; break }
        }
        return MathStudioToolResult(ok("ok" to okAll, "results" to results), true)
    }

    private suspend fun executePythonCell(
        ctx: MathStudioApiContext,
        cell: com.xnotes.python.NotebookCell,
        placeImages: Boolean,
        placeTables: Boolean,
    ): JSONObject {
        val dir = ComputeManager.sandboxDirFor(ctx.noteKey).apply { mkdirs() }
        withContext(Dispatchers.Main) {
            cell.clearResult()
            cell.running = true
            cell.queued = true
        }
        withContext(Dispatchers.IO) {
            runCatching { SandboxStore.restoreFiles(dir, ctx.python.files.toList()) }
        }
        val latch = CountDownLatch(1)
        var result: KernelResult? = null
        withContext(Dispatchers.Main) {
            ComputeManager.register(ctx.noteKey, ctx.noteTitle, dir.absolutePath, ctx.python.allowBackground)
            ComputeManager.submitCell(ctx.noteKey, cell.id, cell.code, dir.absolutePath) { r ->
                result = r
                latch.countDown()
            }
        }
        val finished = withContext(Dispatchers.IO) { latch.await(180, TimeUnit.SECONDS) }
        val r = result
        if (!finished || r == null) {
            withContext(Dispatchers.Main) {
                cell.running = false
                cell.queued = false
                cell.error = "Timed out waiting for Python"
            }
            return fail("Python execution timed out").put("cell_id", cell.id)
        }
        withContext(Dispatchers.Main) {
            cell.applyResult(r)
            if (!r.cancelled) ctx.python.variables = r.variables
        }
        val files = withContext(Dispatchers.IO) { runCatching { SandboxStore.scan(dir) }.getOrDefault(ctx.python.files.toList()) }
        var placedImages = 0
        var placedTables = 0
        withContext(Dispatchers.Main) {
            for (out in r.outputs) {
                if (out.type == "image" && placeImages && ctx.callbacks.placePython(out)) placedImages++
                if (out.type == "table" && placeTables && ctx.callbacks.placePython(out)) placedTables++
            }
            ctx.python.replaceFiles(files)
        }
        val outputs = JSONArray()
        for (out in r.outputs.take(16)) {
            val o = JSONObject().put("type", out.type)
            when (out.type) {
                "text" -> o.put("text", out.text.take(1200))
                "latex" -> { o.put("latex", out.latex.take(1200)); o.put("text", out.text.take(600)) }
                "markdown" -> o.put("text", out.text.take(1200))
                "table" -> o.put("columns", JSONArray(out.columns)).put("rows", JSONArray(out.rows.take(10).map { JSONArray(it) })).put("total_rows", out.totalRows)
                "image" -> o.put("width", out.width).put("height", out.height).put("placed", placeImages)
                else -> o.put("text", out.text.take(600))
            }
            outputs.put(o)
        }
        return ok(
            "ok" to (r.ok && !r.cancelled),
            "cell_id" to cell.id,
            "stdout" to r.stdout.take(3000),
            "stderr" to r.stderr.take(1200),
            "error" to r.error,
            "outputs" to outputs,
            "placed_images" to placedImages,
            "placed_tables" to placedTables,
        )
    }

    private fun pythonRestart(ctx: MathStudioApiContext): MathStudioToolResult {
        ComputeManager.restartSession(ctx.noteKey)
        ctx.python.variables = emptyList()
        return MathStudioToolResult(ok("ok" to true), true)
    }

    private fun pythonInterrupt(ctx: MathStudioApiContext): MathStudioToolResult {
        ComputeManager.cancelTasks(ctx.noteKey)
        return MathStudioToolResult(ok("ok" to true), false)
    }

    private fun pythonReadNotebook(ctx: MathStudioApiContext): MathStudioToolResult {
        val cells = JSONArray()
        for (cell in ctx.python.cells) {
            val o = JSONObject()
                .put("id", cell.id)
                .put("kind", cell.kind)
                .put("code", cell.code.take(4000))
                .put("exec", cell.execCount)
                .put("running", cell.busy)
            if (cell.stdout.isNotBlank()) o.put("stdout", cell.stdout.take(1500))
            if (cell.stderr.isNotBlank()) o.put("stderr", cell.stderr.take(800))
            if (cell.error != null) o.put("error", cell.error!!.take(800))
            if (cell.outputs.isNotEmpty()) {
                o.put("outputs", JSONArray(cell.outputs.take(16).map { out ->
                    JSONObject().put("type", out.type).put(
                        "preview", when (out.type) {
                            "table" -> "${out.rows.size}×${out.columns.size} table"
                            "image" -> "${out.width}×${out.height} image"
                            "latex" -> out.latex.take(300)
                            else -> out.text.take(300)
                        },
                    )
                }))
            }
            cells.put(o)
        }
        return MathStudioToolResult(ok("ok" to true, "cells" to cells), false)
    }

    private suspend fun htmlInsertAnimation(args: JSONObject, ctx: MathStudioApiContext): MathStudioToolResult {
        val rawHtml = args.str("html") ?: return MathStudioToolResult(fail("Missing html"), false)
        val html = HtmlAnimationTool.normalizeSource(rawHtml)
        HtmlAnimationTool.validate(html)?.let { return MathStudioToolResult(fail(it), false) }
        val title = HtmlAnimationTool.cleanTitle(args.str("title") ?: args.str("name"))
        val afterPage = when {
            !args.has("after_page") || args.isNull("after_page") -> null
            else -> {
                val raw = args.num("after_page")
                    ?: return MathStudioToolResult(fail("after_page must be a page number"), false)
                raw.toInt().coerceAtLeast(0)
            }
        }
        val result = ctx.callbacks.insertHtmlAnimation(title, html, afterPage)
        if (!result.ok) {
            return MathStudioToolResult(fail(result.error ?: "Could not insert the HTML animation page"), false)
        }
        val bytes = html.toByteArray(Charsets.UTF_8).size
        val payload = ok(
            "ok" to true,
            "inserted" to true,
            "kind" to "html_animation",
            "page" to result.pageNumber,
            "title" to result.title.ifBlank { title },
            "file" to result.file.ifBlank { HtmlAnimationTool.fileName(title) },
            "bytes" to (result.bytes.takeIf { it > 0 } ?: bytes),
            "allow_network" to false,
            "hint" to "The page is sandboxed offline; press Run simulation in the page header to start the animation.",
        )
        return MathStudioToolResult(payload, true)
    }

    private suspend fun mermaidCreateDiagram(args: JSONObject, ctx: MathStudioApiContext): MathStudioToolResult {
        val raw = args.str("source") ?: args.str("mermaid") ?: args.str("code")
            ?: return MathStudioToolResult(fail("Missing source"), false)
        val source = MermaidTool.normalizeSource(raw)
        MermaidTool.validate(source)?.let { return MathStudioToolResult(fail(it), false) }
        val theme = MermaidTool.normalizeTheme(args.str("theme"))
        val replaceSelected = args.optBoolean("replace_selected", false)
        val result = ctx.callbacks.createMermaidDiagram(source, theme, replaceSelected)
        if (!result.ok) {
            return MathStudioToolResult(fail(result.error ?: "Could not create the Mermaid diagram"), false)
        }
        val payload = ok(
            "ok" to true,
            "inserted" to !result.replaced,
            "updated" to result.replaced,
            "kind" to "mermaid_diagram",
            "width" to result.width,
            "height" to result.height,
            "theme" to result.theme.ifBlank { theme },
            "source_chars" to source.length,
            "editable" to true,
            "hint" to "Editable Mermaid diagram placed as a regular image; select it and choose Edit Mermaid code to revise the source.",
        )
        return MathStudioToolResult(payload, true)
    }

    private fun leanPayload(project: com.xnotes.core.model.LeanProject, activeFile: String? = null, includeSource: Boolean = false): JSONObject {
        val files = JSONArray()
        for (f in project.files.take(32)) {
            val o = JSONObject().put("name", f.name).put("chars", f.source.length)
            if (includeSource && (activeFile == null || f.name == activeFile)) o.put("source", f.source.take(120_000))
            files.put(o)
        }
        val body = ok(
            "project_id" to project.id,
            "name" to project.name,
            "title" to project.displayTitle(),
            "active_file" to project.activeFile(),
            "files" to files,
            "status" to project.status,
            "verified" to (project.leanStatus == com.xnotes.core.model.LeanStatus.VERIFIED),
            "toolchain" to project.toolchain,
            "server_url" to project.serverUrl,
            "backend_mode" to project.backendMode,
            "goal" to project.cachedGoal.take(4000),
        )
        if (includeSource) body.put("source", LeanToolSelection.file(project, activeFile).source.take(120_000))
        return body
    }

    private fun leanListProjects(ctx: MathStudioApiContext): MathStudioToolResult {
        val bridge = ctx.callbacks.lean ?: return MathStudioToolResult(fail("Lean 4 tools are only available on an open note"), false)
        val arr = JSONArray()
        for (p in bridge.projects().take(64)) {
            arr.put(JSONObject()
                .put("project_id", p.id)
                .put("name", p.name)
                .put("title", p.displayTitle())
                .put("active_file", p.activeFile().name)
                .put("files", JSONArray(p.files.map { it.name }))
                .put("status", p.status)
                .put("toolchain", p.toolchain)
                .put("server_url", p.serverUrl)
                .put("goal", p.cachedGoal.take(1000)))
        }
        return MathStudioToolResult(ok("ok" to true, "projects" to arr, "count" to arr.length()), false)
    }

    private fun leanOpenProject(args: JSONObject, ctx: MathStudioApiContext): MathStudioToolResult {
        val bridge = ctx.callbacks.lean ?: return MathStudioToolResult(fail("Lean 4 tools are only available on an open note"), false)
        val id = args.str("project_id") ?: args.str("name")
        val opened = bridge.openProject(id)
            ?: return MathStudioToolResult(fail("Lean project '$id' was not found"), false)
        return MathStudioToolResult(ok("ok" to true, "project" to leanPayload(opened, includeSource = false)), false)
    }

    private fun leanCreateProject(args: JSONObject, ctx: MathStudioApiContext): MathStudioToolResult {
        val bridge = ctx.callbacks.lean ?: return MathStudioToolResult(fail("Lean 4 tools are only available on an open note"), false)
        val rawSource = args.str("source")
        val source = rawSource?.let { LeanProofTool.normalizeSource(it) }
        if (source != null && source.length > LeanProofTool.MAX_SOURCE_CHARS) {
            return MathStudioToolResult(fail("Lean source is too large (max ${LeanProofTool.MAX_SOURCE_CHARS} chars)"), false)
        }
        val color = LeanProofTool.color(args, bridge.projects().size)
        val openStudio = args.flag("open_studio") ?: true
        val created = bridge.createProject(
            name = args.str("title") ?: args.str("name"),
            source = source,
            fileName = args.str("file"),
            toolchain = args.str("toolchain"),
            serverUrl = args.str("server_url"),
            color = color,
            openStudio = openStudio,
        ) ?: return MathStudioToolResult(fail("Could not create the Lean project (check the file name and server URL)"), false)
        val payload = ok(
            "ok" to true,
            "created" to true,
            "project" to leanPayload(created, activeFile = created.activeFile().name, includeSource = true),
            "project_id" to created.id,
            "icon" to JSONObject()
                .put("title", created.name)
                .put("color", com.xnotes.core.model.Rgba.toHex(color))
                .put("placed", true)
                .put("status", created.status),
            "studio_opened" to openStudio,
            "note" to "The Lean 4 project and coloured proof icon were created on the active note/canvas.",
        )
        return MathStudioToolResult(payload, true)
    }

    private fun leanCreateProof(args: JSONObject, ctx: MathStudioApiContext): MathStudioToolResult {
        val bridge = ctx.callbacks.lean ?: return MathStudioToolResult(fail("Lean 4 tools are only available on an open note"), false)
        val rawTitle = args.str("title") ?: args.str("name")
            ?: return MathStudioToolResult(fail("Missing title for the Lean proof project"), false)
        val rawSource = args.str("source")
            ?: return MathStudioToolResult(fail("Missing Lean source for the proof"), false)
        val source = LeanProofTool.normalizeSource(rawSource)
        if (source.length > LeanProofTool.MAX_SOURCE_CHARS) {
            return MathStudioToolResult(fail("Lean source is too large (max ${LeanProofTool.MAX_SOURCE_CHARS} chars)"), false)
        }
        val title = LeanProofTool.title(rawTitle, source)
        val entryFile = LeanProofTool.fileName(args.str("file"), title, source)
        val color = LeanProofTool.color(args, bridge.projects().size)
        val openStudio = args.flag("open_studio") ?: true
        val created = bridge.createProject(
            name = title,
            source = source,
            fileName = entryFile,
            toolchain = args.str("toolchain"),
            serverUrl = args.str("server_url"),
            color = color,
            openStudio = openStudio,
        ) ?: return MathStudioToolResult(fail("Could not create the Lean proof project (check the file name and server URL)"), false)
        val backend = if (created.serverUrl.isBlank()) "built-in" else created.backendMode.ifBlank { "companion" }
        val payload = ok(
            "ok" to true,
            "created" to true,
            "project" to leanPayload(created, activeFile = created.activeFile().name, includeSource = true),
            "project_id" to created.id,
            "title" to created.name,
            "file" to created.activeFile().name,
            "status" to created.status,
            "color" to com.xnotes.core.model.Rgba.toHex(color),
            "icon" to JSONObject()
                .put("title", created.name)
                .put("color", com.xnotes.core.model.Rgba.toHex(color))
                .put("placed", true)
                .put("status", created.status),
            "studio_opened" to openStudio,
            "backend" to backend,
            "note" to LeanProofTool.verificationNote(openStudio),
        )
        return MathStudioToolResult(payload, true)
    }

    private fun leanResolve(args: JSONObject, ctx: MathStudioApiContext): Pair<LeanToolBridge, com.xnotes.core.model.LeanProject>? {
        val bridge = ctx.callbacks.lean ?: return null
        val project = LeanToolSelection.project(bridge.projects(), args.str("project_id")) ?: return null
        return bridge to project
    }

    private fun leanGetSource(args: JSONObject, ctx: MathStudioApiContext): MathStudioToolResult {
        val (_, project) = leanResolve(args, ctx) ?: return MathStudioToolResult(fail("No Lean project found on this note"), false)
        val file = LeanToolSelection.file(project, args.str("file"))
        return MathStudioToolResult(leanPayload(project, activeFile = file.name, includeSource = true).put("ok", true), false)
    }

    private fun leanSetSource(args: JSONObject, ctx: MathStudioApiContext): MathStudioToolResult {
        val bridge = ctx.callbacks.lean ?: return MathStudioToolResult(fail("Lean 4 tools are only available on an open note"), false)
        val source = args.str("source") ?: return MathStudioToolResult(fail("Missing source"), false)
        if (source.length > 200_000) return MathStudioToolResult(fail("Lean source is too large (max 200,000 chars)"), false)
        val fileArg = args.str("file")
        val updated = bridge.setSource(args.str("project_id"), fileArg, source, args.flag("append") ?: false)
            ?: return MathStudioToolResult(fail("No Lean project/file found"), false)
        val status = bridge.check(updated.id, fileArg ?: LeanToolSelection.file(updated, fileArg).name)
        val result = leanPayload(updated, activeFile = LeanToolSelection.file(updated, fileArg).name, includeSource = false).put("ok", true).put("status", status)
        return MathStudioToolResult(result, true)
    }

    private fun leanAddFile(args: JSONObject, ctx: MathStudioApiContext): MathStudioToolResult {
        val bridge = ctx.callbacks.lean ?: return MathStudioToolResult(fail("Lean 4 tools are only available on an open note"), false)
        val name = args.str("name") ?: return MathStudioToolResult(fail("Missing file name"), false)
        val source = args.str("source")
        if (source != null && source.length > 200_000) return MathStudioToolResult(fail("Lean source is too large"), false)
        val updated = bridge.addFile(args.str("project_id"), name, source)
            ?: return MathStudioToolResult(fail("Could not add the Lean file"), false)
        return MathStudioToolResult(ok("ok" to true, "project" to leanPayload(updated, includeSource = false)), true)
    }

    private fun leanSetServer(args: JSONObject, ctx: MathStudioApiContext): MathStudioToolResult {
        val bridge = ctx.callbacks.lean ?: return MathStudioToolResult(fail("Lean 4 tools are only available on an open note"), false)
        val raw = args.str("server_url") ?: ""
        val project = LeanToolSelection.project(bridge.projects(), args.str("project_id"))
            ?: return MathStudioToolResult(fail("No Lean project found on this note"), false)
        val updated = bridge.setServer(project.id, raw)
            ?: return MathStudioToolResult(fail("Invalid Lean LSP URL; use wss:// (or ws://localhost)"), false)
        return MathStudioToolResult(ok("ok" to true, "project" to leanPayload(updated, includeSource = false)), true)
    }

    private fun leanCheck(args: JSONObject, ctx: MathStudioApiContext): MathStudioToolResult {
        val bridge = ctx.callbacks.lean ?: return MathStudioToolResult(fail("Lean 4 tools are only available on an open note"), false)
        val project = LeanToolSelection.project(bridge.projects(), args.str("project_id"))
            ?: return MathStudioToolResult(fail("No Lean project found on this note"), false)
        val fileArg = args.str("file")
        val status = bridge.check(project.id, fileArg)
        val updated = LeanToolSelection.project(bridge.projects(), project.id) ?: project
        val payload = leanPayload(updated, activeFile = LeanToolSelection.file(updated, fileArg).name, includeSource = false)
            .put("ok", status != "error")
            .put("status", status)
        if (updated.serverUrl.isBlank()) {
            payload.put("note", "No Lean LSP server is configured; the bundled offline Core/Std runtime checks the project when the studio is open, while offline status only detects sorry/admit. Configure a wss:// Lean 4 LSP bridge for remote/Mathlib verification.")
        } else {
            payload.put("note", "The Lean studio was opened to connect the configured LSP server; live goals/diagnostics appear in the Infoview and update the cached goal.")
        }
        return MathStudioToolResult(payload, true)
    }

    private fun leanInsertMarkdown(args: JSONObject, ctx: MathStudioApiContext): MathStudioToolResult {
        val bridge = ctx.callbacks.lean ?: return MathStudioToolResult(fail("Lean 4 tools are only available on an open note"), false)
        val project = LeanToolSelection.project(bridge.projects(), args.str("project_id"))
            ?: return MathStudioToolResult(fail("No Lean project found on this note"), false)
        val file = LeanToolSelection.file(project, args.str("file"))
        val ok = bridge.placeMarkdown(project.id, file.name)
        return MathStudioToolResult(ok("ok" to ok, "inserted" to ok, "project_id" to project.id, "file" to file.name), ok)
    }

    private fun leanInsertSnapshot(args: JSONObject, ctx: MathStudioApiContext): MathStudioToolResult {
        val bridge = ctx.callbacks.lean ?: return MathStudioToolResult(fail("Lean 4 tools are only available on an open note"), false)
        val project = LeanToolSelection.project(bridge.projects(), args.str("project_id"))
            ?: return MathStudioToolResult(fail("No Lean project found on this note"), false)
        val file = LeanToolSelection.file(project, args.str("file"))
        val useGoal = args.flag("goal") ?: false
        val ok = bridge.placeSnapshot(project.id, file.name, useGoal)
        return MathStudioToolResult(ok("ok" to ok, "inserted" to ok, "kind" to if (useGoal) "goal" else "proof"), ok)
    }

    private fun leanUpdateCanvas(args: JSONObject, ctx: MathStudioApiContext): MathStudioToolResult {
        val bridge = ctx.callbacks.lean ?: return MathStudioToolResult(fail("Lean 4 tools are only available on an open note"), false)
        val project = LeanToolSelection.project(bridge.projects(), args.str("project_id"))
            ?: return MathStudioToolResult(fail("No Lean project found on this note"), false)
        val updated = bridge.updateBlocks(project.id)
        return MathStudioToolResult(ok("ok" to true, "updated" to updated), updated > 0)
    }

    private fun leanCloseStudio(ctx: MathStudioApiContext): MathStudioToolResult {
        val bridge = ctx.callbacks.lean ?: return MathStudioToolResult(fail("Lean 4 tools are only available on an open note"), false)
        bridge.closeStudio()
        return MathStudioToolResult(ok("ok" to true), false)
    }

    private fun studioCreateInstance(args: JSONObject, ctx: MathStudioApiContext): MathStudioToolResult {
        val rawName = MathStudioInstanceArgs.str(args, "name", "instance_name", "instance_title")
        val name = MathStudioInstanceNaming.clean(rawName)
            ?: return MathStudioToolResult(fail("Missing a descriptive name for the new Math Studio instance"), false)
        val rawTab = MathStudioInstanceArgs.str(args, "tab")
        val tab = if (rawTab != null) {
            MathStudioToolRouting.tabOrNull(rawTab)
                ?: return MathStudioToolResult(fail("Unknown tab '$rawTab'"), false)
        } else null
        val colorIndex = MathStudioInstanceNaming.colorIndex(args)
        val id = ctx.callbacks.createInstance(name, colorIndex)
            ?: return MathStudioToolResult(fail("Could not place the Math Studio instance button on the active note/canvas"), false)
        if (tab != null) ctx.callbacks.selectTab(tab)
        return MathStudioToolResult(
            ok(
                "ok" to true,
                "instance_id" to id,
                "instance_name" to name,
                "placed" to true,
            ).apply { if (tab != null) put("tab", tab) },
            true,
        )
    }

    private fun studioListInstances(ctx: MathStudioApiContext): MathStudioToolResult {
        val instances = JSONArray()
        for (ref in ctx.callbacks.listInstances().take(200)) {
            val item = JSONObject()
                .put("instance_id", ref.id)
                .put("name", ref.name)
            if (ref.tab.isNotBlank()) item.put("tab", ref.tab)
            instances.put(item)
        }
        return MathStudioToolResult(
            ok("ok" to true, "instances" to instances, "count" to instances.length()),
            false,
        )
    }

    private fun catalogSearch(args: JSONObject): MathStudioToolResult {
        val q = (args.str("query") ?: "").trim().lowercase()
        val functions = MathCatalog.functions.filter { f ->
            q.isEmpty() || f.name.lowercase().contains(q) || f.aliases.any { it.lowercase().contains(q) } ||
                f.syntax.lowercase().contains(q) || f.description.lowercase().contains(q)
        }.take(12).map { JSONObject().put("name", it.name).put("syntax", it.syntax).put("description", it.description) }
        val constants = MathCatalog.constants.filter { c ->
            q.isEmpty() || c.name.lowercase().contains(q) || c.value.lowercase().contains(q) || c.description.lowercase().contains(q)
        }.take(12).map { JSONObject().put("name", it.name).put("value", it.value).put("description", it.description) }
        return MathStudioToolResult(ok("ok" to true, "functions" to JSONArray(functions), "constants" to JSONArray(constants)), false)
    }

    private fun studioOpenTab(args: JSONObject, ctx: MathStudioApiContext): MathStudioToolResult {
        val raw = args.str("tab") ?: return MathStudioToolResult(fail("Missing tab"), false)
        val tab = enumOrNull(raw, MathTab.entries.map { it.name }.toTypedArray())
            ?: return MathStudioToolResult(fail("Unknown tab '$raw'"), false)
        ctx.callbacks.selectTab(tab)
        return MathStudioToolResult(ok("ok" to true, "tab" to tab), false)
    }
}
