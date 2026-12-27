package com.xnotes.python

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** One rich result item produced by a notebook cell. */
data class PythonOutput(
    val type: String,
    val text: String = "",
    val latex: String = "",
    val columns: List<String> = emptyList(),
    val rows: List<List<String>> = emptyList(),
    val totalRows: Int = 0,
    val imageBase64: String = "",
    val mime: String = "image/png",
    val width: Int = 0,
    val height: Int = 0,
    val source: String = "",
    val isResult: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("type", type)
        .put("text", text)
        .put("latex", latex)
        .put("columns", JSONArray(columns))
        .put("rows", JSONArray(rows.map { JSONArray(it) }))
        .put("totalRows", totalRows)
        .put("image", imageBase64)
        .put("mime", mime)
        .put("width", width)
        .put("height", height)
        .put("source", source)
        .put("result", isResult)

    companion object {
        private val OUTPUT_TYPES = setOf("text", "latex", "markdown", "table", "image", "error")

        fun fromJson(o: JSONObject): PythonOutput? {
            val type = o.optString("type", "").takeIf { it in OUTPUT_TYPES } ?: return null
            val cols = o.optJSONArray("columns")
            val columns = if (cols == null) emptyList() else List(cols.length()) { i -> cols.optString(i, "") }
            val rowsArray = o.optJSONArray("rows")
            val rows = if (rowsArray == null) emptyList() else List(rowsArray.length()) { r ->
                val row = rowsArray.optJSONArray(r)
                if (row == null) emptyList() else List(row.length()) { c -> valueText(row.opt(c)) }
            }
            return PythonOutput(
                type = type,
                text = o.optString("text", ""),
                latex = o.optString("latex", ""),
                columns = columns,
                rows = rows,
                totalRows = o.optInt("totalRows", rows.size),
                imageBase64 = o.optString("image", ""),
                mime = o.optString("mime", "image/png"),
                width = o.optInt("width", 0),
                height = o.optInt("height", 0),
                source = o.optString("source", ""),
                isResult = o.optBoolean("result", false),
            )
        }

        fun fromKernel(o: JSONObject): PythonOutput? {
            val type = o.optString("type", "").takeIf { it in OUTPUT_TYPES } ?: return null
            val cols = o.optJSONArray("columns")
            val columns = if (cols == null) emptyList() else List(cols.length()) { i -> cols.optString(i, "") }
            val rowsArray = o.optJSONArray("rows")
            val rows = if (rowsArray == null) emptyList() else List(rowsArray.length()) { r ->
                val row = rowsArray.optJSONArray(r)
                if (row == null) emptyList() else List(row.length()) { c -> valueText(row.opt(c)) }
            }
            return PythonOutput(
                type = type,
                text = o.optString("text", ""),
                latex = o.optString("latex", ""),
                columns = columns,
                rows = rows,
                totalRows = o.optInt("totalRows", rows.size),
                imageBase64 = o.optString("data", ""),
                mime = o.optString("mime", "image/png"),
                width = o.optInt("width", 0),
                height = o.optInt("height", 0),
                source = o.optString("source", ""),
                isResult = o.optBoolean("result", false),
            )
        }

        private fun valueText(v: Any?): String = when {
            v == null || v == JSONObject.NULL -> "null"
            v is Double && v.isFinite() && v == Math.rint(v) && kotlin.math.abs(v) < 1e15 -> v.toLong().toString()
            v is Float && v.isFinite() && v == Math.rint(v.toDouble()).toFloat() && kotlin.math.abs(v) < 1e7f -> v.toLong().toString()
            v is JSONArray -> (0 until v.length()).joinToString(", ", "[", "]") { valueText(v.opt(it)) }
            else -> v.toString()
        }
    }
}

/** A variable summary shown in the inspector; values stay inside the Python namespace. */
data class KernelVariable(
    val name: String,
    val type: String = "",
    val shape: String = "",
    val preview: String = "",
    val module: String = "",
) {
    fun toJson(): JSONObject = JSONObject()
        .put("name", name)
        .put("type", type)
        .put("shape", shape)
        .put("preview", preview)
        .put("module", module)

    companion object {
        fun fromJson(o: JSONObject): KernelVariable? {
            val name = o.optString("name", "").takeIf { it.isNotBlank() } ?: return null
            return KernelVariable(
                name = name,
                type = o.optString("type", ""),
                shape = o.optString("shape", ""),
                preview = o.optString("preview", ""),
                module = o.optString("module", ""),
            )
        }
    }
}

/** Parsed result of one cell execution. */
data class KernelResult(
    val ok: Boolean,
    val execCount: Int,
    val stdout: String = "",
    val stderr: String = "",
    val outputs: List<PythonOutput> = emptyList(),
    val variables: List<KernelVariable> = emptyList(),
    val error: String? = null,
    val traceback: String = "",
    val durationMs: Long = 0L,
    val cancelled: Boolean = false,
) {
    companion object {
        fun cancelled(cellId: String, execCount: Int = 0): KernelResult =
            KernelResult(ok = false, execCount = execCount, error = "Cancelled", durationMs = 0L, cancelled = true)

        fun parse(raw: String, cancelRequested: Boolean = false): KernelResult {
            return runCatching {
                val o = JSONObject(raw)
                val outputsArray = o.optJSONArray("outputs")
                val outputs = ArrayList<PythonOutput>()
                if (outputsArray != null) {
                    for (i in 0 until outputsArray.length()) {
                        val item = outputsArray.optJSONObject(i) ?: continue
                        PythonOutput.fromKernel(item)?.let { outputs.add(it) }
                    }
                }
                val variablesArray = o.optJSONArray("variables")
                val variables = ArrayList<KernelVariable>()
                if (variablesArray != null) {
                    for (i in 0 until variablesArray.length()) {
                        val item = variablesArray.optJSONObject(i) ?: continue
                        KernelVariable.fromJson(item)?.let { variables.add(it) }
                    }
                }
                val errorType = o.optString("errorType", "")
                val error = if (o.optBoolean("ok", false)) null else o.optString("error", "Execution failed").ifBlank { "Execution failed" }
                KernelResult(
                    ok = o.optBoolean("ok", false),
                    execCount = o.optInt("execCount", 0),
                    stdout = o.optString("stdout", ""),
                    stderr = o.optString("stderr", ""),
                    outputs = outputs,
                    variables = variables,
                    error = error,
                    traceback = o.optString("traceback", ""),
                    durationMs = o.optLong("durationMs", 0L),
                    cancelled = cancelRequested || errorType == "KeyboardInterrupt",
                )
            }.getOrElse {
                KernelResult(
                    ok = false,
                    execCount = 0,
                    error = "Invalid response from Python engine: ${it.message ?: it.javaClass.simpleName}",
                )
            }
        }
    }
}

/** A file mirrored inside the note bundle and the note's internal sandbox. */
data class SandboxFile(
    val name: String,
    val size: Long = 0L,
    val mime: String = "application/octet-stream",
    val dataBase64: String = "",
) {
    fun toJson(): JSONObject = JSONObject()
        .put("name", name)
        .put("size", size)
        .put("mime", mime)
        .put("data", dataBase64)

    companion object {
        fun fromJson(o: JSONObject): SandboxFile? {
            val name = o.optString("name", "").trim()
            if (name.isEmpty()) return null
            return SandboxFile(
                name = name,
                size = o.optLong("size", 0L),
                mime = o.optString("mime", "application/octet-stream"),
                dataBase64 = o.optString("data", ""),
            )
        }
    }
}

/** One Jupyter-style cell: source plus its latest cached execution result. */
class NotebookCell(
    val id: String = UUID.randomUUID().toString(),
    code: String = "",
    outputs: List<PythonOutput> = emptyList(),
    execCount: Int = 0,
    stdout: String = "",
    stderr: String = "",
    error: String? = null,
    traceback: String = "",
    durationMs: Long = 0L,
    kind: String = KIND_CODE,
) {
    var editor by mutableStateOf(TextFieldValue(code, TextRange(code.length)))
    var outputs by mutableStateOf(outputs)
    var execCount by mutableStateOf(execCount)
    var stdout by mutableStateOf(stdout)
    var stderr by mutableStateOf(stderr)
    var error by mutableStateOf(error)
    var traceback by mutableStateOf(traceback)
    var durationMs by mutableStateOf(durationMs)
    var running by mutableStateOf(false)
    var queued by mutableStateOf(false)
    var cancelRequested by mutableStateOf(false)
    var kind by mutableStateOf(normalizeCellKind(kind))

    val code: String get() = editor.text
    val busy: Boolean get() = running || queued
    val isCode: Boolean get() = kind == KIND_CODE
    val isMarkdown: Boolean get() = kind == KIND_MARKDOWN
    val hasOutput: Boolean get() = outputs.isNotEmpty() || stdout.isNotEmpty() || stderr.isNotEmpty() || error != null

    fun setCode(text: String, selection: TextRange = TextRange(text.length)) {
        editor = TextFieldValue(text, selection.coerceIn(text.length))
    }

    fun insert(text: String) {
        val value = editor
        val start = value.selection.start.coerceIn(0, value.text.length)
        val end = value.selection.end.coerceIn(start, value.text.length)
        val next = value.text.replaceRange(start, end, text)
        editor = TextFieldValue(next, TextRange(start + text.length))
    }

    fun appendOutput(output: PythonOutput) {
        outputs = outputs + output
    }

    fun clearResult() {
        outputs = emptyList()
        stdout = ""
        stderr = ""
        error = null
        traceback = ""
        durationMs = 0L
    }

    /** Clear only the outputs, keeping the input prompt number like Jupyter. */
    fun clearOutput() {
        if (busy) return
        clearResult()
    }

    fun applyResult(result: KernelResult) {
        running = false
        queued = false
        cancelRequested = false
        durationMs = result.durationMs
        execCount = result.execCount.takeIf { it > 0 } ?: execCount
        if (result.cancelled) {
            error = "Cancelled"
            traceback = ""
            return
        }
        stdout = result.stdout
        stderr = result.stderr
        outputs = result.outputs
        error = result.error
        traceback = result.traceback
    }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("kind", kind)
        .put("code", code)
        .put("exec", execCount)
        .put("stdout", stdout)
        .put("stderr", stderr)
        .put("error", error ?: JSONObject.NULL)
        .put("traceback", traceback)
        .put("durationMs", durationMs)
        .put("outputs", JSONArray(outputs.map { it.toJson() }))

    companion object {
        fun fromJson(o: JSONObject): NotebookCell {
            val id = o.optString("id", "").takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
            val outputsArray = o.optJSONArray("outputs")
            val outputs = ArrayList<PythonOutput>()
            if (outputsArray != null) {
                for (i in 0 until outputsArray.length()) {
                    val item = outputsArray.optJSONObject(i) ?: continue
                    PythonOutput.fromJson(item)?.let { outputs.add(it) }
                }
            }
            return NotebookCell(
                id = id,
                code = o.optString("code", o.optString("source", "")),
                outputs = outputs,
                execCount = o.optInt("exec", o.optInt("execCount", 0)),
                stdout = o.optString("stdout", ""),
                stderr = o.optString("stderr", ""),
                error = if (o.isNull("error")) null else o.optString("error", "").takeIf { it.isNotBlank() },
                traceback = o.optString("traceback", ""),
                durationMs = o.optLong("durationMs", 0L),
                kind = normalizeCellKind(o.optString("kind", KIND_CODE)),
            )
        }
    }
}

const val KIND_CODE = "code"
const val KIND_MARKDOWN = "markdown"

private fun normalizeCellKind(raw: String?): String =
    if (raw == KIND_MARKDOWN) KIND_MARKDOWN else KIND_CODE

private fun TextRange.coerceIn(length: Int): TextRange {
    val s = start.coerceIn(0, length)
    val e = end.coerceIn(0, length)
    return if (s <= e) TextRange(s, e) else TextRange(e, s)
}

/**
 * All notebook state that travels in Math Studio's per-note snapshot: cells, cached outputs,
 * imported sandbox files, variable summaries and the background-execution preference.
 */
class PythonNotebookState {
    val cells = mutableStateListOf<NotebookCell>()
    var variables by mutableStateOf<List<KernelVariable>>(emptyList())
    val files = mutableStateListOf<SandboxFile>()
    var allowBackground by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var restoredFromBundle by mutableStateOf(false)

    fun ensureCell() {
        if (cells.isEmpty()) cells.add(NotebookCell())
    }

    fun addCell(afterIndex: Int? = null, code: String = "", kind: String = KIND_CODE): NotebookCell {
        val cell = NotebookCell(code = code, kind = kind)
        val index = afterIndex?.let { (it + 1).coerceIn(0, cells.size) } ?: cells.size
        cells.add(index, cell)
        return cell
    }

    fun addCellAt(index: Int, code: String = "", kind: String = KIND_CODE): NotebookCell {
        val cell = NotebookCell(code = code, kind = kind)
        cells.add(index.coerceIn(0, cells.size), cell)
        return cell
    }

    /** Replace the notebook cells (for example after importing a Jupyter file), keeping at least one cell. */
    fun replaceCells(list: List<NotebookCell>) {
        cells.clear()
        cells.addAll(list)
        ensureCell()
    }

    fun removeCell(id: String) {
        val index = cells.indexOfFirst { it.id == id }
        if (index < 0) return
        cells.removeAt(index)
        if (cells.isEmpty()) cells.add(NotebookCell())
    }

    fun cellById(id: String): NotebookCell? = cells.firstOrNull { it.id == id }

    fun cellIndex(id: String): Int = cells.indexOfFirst { it.id == id }

    fun moveCell(id: String, delta: Int): Boolean {
        val from = cellIndex(id)
        if (from < 0) return false
        val to = (from + delta).coerceIn(0, cells.lastIndex)
        if (to == from) return false
        val cell = cells.removeAt(from)
        cells.add(to, cell)
        return true
    }

    /** Copy a cell's source and type directly below it, without stale outputs. */
    fun duplicateCell(id: String): NotebookCell? {
        val index = cellIndex(id)
        if (index < 0) return null
        val source = cells[index]
        val copy = NotebookCell(code = source.code, kind = source.kind)
        cells.add((index + 1).coerceIn(0, cells.size), copy)
        return copy
    }

    fun setCellKind(id: String, kind: String) {
        cellById(id)?.kind = normalizeCellKind(kind)
    }

    fun clearAllOutputs() {
        for (cell in cells) cell.clearOutput()
    }

    fun replaceFiles(list: List<SandboxFile>) {
        files.clear()
        files.addAll(list)
    }

    fun toJson(): JSONObject = JSONObject()
        .put("v", 1)
        .put("allowBackground", allowBackground)
        .put("cells", JSONArray(cells.map { it.toJson() }))
        .put("variables", JSONArray(variables.map { it.toJson() }))
        .put("files", JSONArray(files.map { it.toJson() }))

    fun toJsonString(): String = toJson().toString()

    fun restore(o: JSONObject?) {
        if (o == null) return
        allowBackground = o.optBoolean("allowBackground", false)
        cells.clear()
        val cellArray = o.optJSONArray("cells")
        if (cellArray != null) {
            for (i in 0 until cellArray.length()) {
                val item = cellArray.optJSONObject(i) ?: continue
                cells.add(NotebookCell.fromJson(item))
            }
        }
        variables = o.optJSONArray("variables")?.let { array ->
            val out = ArrayList<KernelVariable>()
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                KernelVariable.fromJson(item)?.let { out.add(it) }
            }
            out
        } ?: emptyList()
        files.clear()
        o.optJSONArray("files")?.let { array ->
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                SandboxFile.fromJson(item)?.let { files.add(it) }
            }
        }
        restoredFromBundle = true
        error = null
    }

    fun restore(json: String?) {
        if (json.isNullOrBlank()) return
        runCatching { restore(JSONObject(json)) }
    }
}
