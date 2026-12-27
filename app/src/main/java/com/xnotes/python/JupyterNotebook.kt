package com.xnotes.python

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.UUID

/**
 * Converts between Math Studio's Python Notebook cells and Jupyter's nbformat 4 JSON.
 *
 * Import/export is purely in-memory: it never executes code or starts the Python engine.
 * Parsing is intentionally strict and bounded so malformed or oversized files fail with a
 * clear error instead of growing the note snapshot without limit.
 */
object JupyterNotebook {
    const val MIME_TYPE = "application/x-ipynb+json"
    const val MAX_BYTES = 16 * 1024 * 1024
    const val MAX_CELLS = 500
    const val MAX_OUTPUTS_PER_CELL = 64
    const val MAX_TEXT_CHARS = 2_000_000

    private const val NBFORMAT = 4
    private const val NBFORMAT_MINOR = 5
    private const val XNOTES_KEY = "xnotes"
    private const val MAX_TABLE_ROWS = 10_000
    private const val MAX_TABLE_COLS = 1_000
    private const val MAX_TABLE_CELLS = 200_000

    private val JUPYTER_ID = Regex("[A-Za-z0-9_-]{1,64}")
    private val UNSAFE_FILENAME = Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]")
    private val TAG_PATTERN = Regex("<[^>]*>")
    private val BLOCK_END_PATTERN = Regex("(?i)</(p|div|li|tr|h[1-6])>")
    private val BREAK_PATTERN = Regex("(?i)<br\\s*/?>")

    enum class Error {
        INVALID_JSON,
        NOT_NOTEBOOK,
        UNSUPPORTED_VERSION,
        INVALID_CELL,
        TOO_LARGE,
        LIMIT_EXCEEDED,
        UNREADABLE,
    }

    class JupyterNotebookException(
        val error: Error,
        cause: Throwable? = null,
    ) : Exception(error.name, cause)

    /** Parse a Jupyter notebook into fresh notebook cells, leaving the current notebook untouched on failure. */
    fun parse(raw: String): List<NotebookCell> {
        val text = raw.removePrefix("\uFEFF")
        if (text.length > MAX_BYTES || text.toByteArray(Charsets.UTF_8).size > MAX_BYTES) {
            throw JupyterNotebookException(Error.TOO_LARGE)
        }
        val root = try {
            JSONObject(text)
        } catch (e: JSONException) {
            throw JupyterNotebookException(Error.INVALID_JSON, e)
        } catch (e: RuntimeException) {
            throw JupyterNotebookException(Error.INVALID_JSON, e)
        }
        val version = when (val rawVersion = root.opt("nbformat")) {
            is Number -> rawVersion.toInt()
            is String -> rawVersion.trim().toIntOrNull()
            else -> null
        } ?: throw JupyterNotebookException(Error.NOT_NOTEBOOK)
        if (version != NBFORMAT) throw JupyterNotebookException(Error.UNSUPPORTED_VERSION)
        val cellsJson = root.optJSONArray("cells") ?: throw JupyterNotebookException(Error.NOT_NOTEBOOK)
        if (cellsJson.length() > MAX_CELLS) throw JupyterNotebookException(Error.LIMIT_EXCEEDED)
        val usedIds = HashSet<String>()
        val cells = ArrayList<NotebookCell>(cellsJson.length())
        for (i in 0 until cellsJson.length()) {
            val obj = cellsJson.optJSONObject(i) ?: throw JupyterNotebookException(Error.INVALID_CELL)
            cells.add(parseCell(obj, usedIds))
        }
        return cells
    }

    /** Serialize notebook cells as a valid nbformat 4.5 Jupyter notebook. */
    fun serialize(cells: List<NotebookCell>): String {
        val cellsArray = JSONArray()
        val usedIds = HashSet<String>()
        cells.forEachIndexed { index, cell ->
            val cellJson = JSONObject()
                .put("id", exportCellId(cell.id, index, usedIds))
                .put("cell_type", if (cell.isMarkdown) "markdown" else "code")
                .put("metadata", JSONObject())
                .put("source", linesArray(cell.code))
            if (cell.isCode) {
                cellJson.put("execution_count", if (cell.execCount > 0) cell.execCount else JSONObject.NULL)
                val outputs = JSONArray()
                if (cell.stdout.isNotEmpty()) outputs.put(streamOutput("stdout", cell.stdout))
                if (cell.stderr.isNotEmpty()) outputs.put(streamOutput("stderr", cell.stderr))
                for (output in cell.outputs) outputs.put(outputJson(cell, output))
                cell.error?.takeIf { it.isNotBlank() }?.let { outputs.put(errorOutput(it, cell.traceback)) }
                cellJson.put("outputs", outputs)
            }
            cellsArray.put(cellJson)
        }
        val metadata = JSONObject()
            .put(
                "kernelspec",
                JSONObject()
                    .put("display_name", "Python 3")
                    .put("language", "python")
                    .put("name", "python3"),
            )
            .put(
                "language_info",
                JSONObject()
                    .put("name", "python")
                    .put("version", "3.10")
                    .put("mimetype", "text/x-python")
                    .put("file_extension", ".py")
                    .put("pygments_lexer", "ipython3"),
            )
        return JSONObject()
            .put("cells", cellsArray)
            .put("metadata", metadata)
            .put("nbformat", NBFORMAT)
            .put("nbformat_minor", NBFORMAT_MINOR)
            .toString(2)
    }

    /** A safe suggested document name for exporting the notebook to a file picker. */
    fun exportFileName(noteTitle: String): String {
        val cleaned = UNSAFE_FILENAME.replace(noteTitle.trim().ifBlank { "notebook" }, "_")
            .trim('.', ' ')
            .ifBlank { "notebook" }
            .take(120)
        val stem = if (cleaned.endsWith(".ipynb", ignoreCase = true)) {
            cleaned.dropLast(".ipynb".length).ifBlank { "notebook" }
        } else {
            cleaned
        }
        return "$stem.ipynb"
    }

    // ------------------------------------------------------------------------ parse

    private fun parseCell(obj: JSONObject, usedIds: MutableSet<String>): NotebookCell {
        val cellType = obj.optString("cell_type", "").trim().lowercase()
        val kind = when (cellType) {
            "code" -> KIND_CODE
            // Raw cells have no native notebook kind; keep their text visible as Markdown.
            "markdown", "raw" -> KIND_MARKDOWN
            else -> throw JupyterNotebookException(Error.INVALID_CELL)
        }
        val source = parseSource(obj.opt("source"))
        var stdout = ""
        var stderr = ""
        var error: String? = null
        var traceback = ""
        var execCount = 0
        val outputs = ArrayList<PythonOutput>()

        if (kind == KIND_CODE) {
            execCount = nonNegativeInt(obj.opt("execution_count"))
            val rawOutputs = obj.opt("outputs")
            if (rawOutputs != null && rawOutputs != JSONObject.NULL) {
                val outputsJson = rawOutputs as? JSONArray ?: throw JupyterNotebookException(Error.INVALID_CELL)
                if (outputsJson.length() > MAX_OUTPUTS_PER_CELL) {
                    throw JupyterNotebookException(Error.LIMIT_EXCEEDED)
                }
                for (i in 0 until outputsJson.length()) {
                    val item = outputsJson.optJSONObject(i) ?: throw JupyterNotebookException(Error.INVALID_CELL)
                    when (item.optString("output_type", "")) {
                        "stream" -> {
                            val chunk = checked(textValue(item.opt("text")))
                            if (item.optString("name", "stdout") == "stderr") {
                                stderr = checkedAppend(stderr, chunk)
                            } else {
                                stdout = checkedAppend(stdout, chunk)
                            }
                        }
                        "error" -> {
                            val ename = item.optString("ename", "").trim()
                            val evalue = item.optString("evalue", "").trim()
                            val message = when {
                                ename.isNotEmpty() && evalue.isNotEmpty() -> "$ename: $evalue"
                                ename.isNotEmpty() -> ename
                                evalue.isNotEmpty() -> evalue
                                else -> "Execution error"
                            }
                            error = checked(message)
                            traceback = checked(textValue(item.opt("traceback")))
                        }
                        "execute_result", "display_data", "update_display_data" -> {
                            val data = item.optJSONObject("data") ?: continue
                            val xnotes = item.optJSONObject("metadata")?.optJSONObject(XNOTES_KEY)
                            val out = parseOutput(data, xnotes, isResult = item.optString("output_type") == "execute_result")
                                ?: continue
                            if (outputs.size >= MAX_OUTPUTS_PER_CELL) {
                                throw JupyterNotebookException(Error.LIMIT_EXCEEDED)
                            }
                            outputs.add(out)
                        }
                        else -> Unit
                    }
                }
            }
        }

        val rawId = obj.optString("id", "")
        val id = if (JUPYTER_ID.matches(rawId) && usedIds.add(rawId)) {
            rawId
        } else {
            newCellId(usedIds)
        }
        return NotebookCell(
            id = id,
            code = source,
            outputs = outputs,
            execCount = execCount,
            stdout = stdout,
            stderr = stderr,
            error = error,
            traceback = traceback,
            kind = kind,
        )
    }

    private fun parseOutput(data: JSONObject, xnotes: JSONObject?, isResult: Boolean): PythonOutput? {
        val hint = xnotes?.optString("type", "")?.trim()?.lowercase().orEmpty()
        if (hint == "table") {
            parseTable(xnotes!!, data, isResult)?.let { return it }
        }
        if (hint.isBlank() || hint == "image") {
            val imageKey = imageMimeKey(data)
            if (imageKey != null) {
                val image = checked(textValue(data.opt(imageKey)))
                if (image.isNotEmpty()) {
                    return PythonOutput(
                        type = "image",
                        imageBase64 = image,
                        mime = imageKey,
                        width = nonNegativeInt(xnotes?.opt("width")),
                        height = nonNegativeInt(xnotes?.opt("height")),
                        isResult = isResult,
                    )
                }
            }
        }
        if (hint.isBlank() || hint == "latex") {
            val latex = rawText(data.opt("text/latex"))
            if (latex.isNotBlank()) {
                return PythonOutput(
                    type = "latex",
                    latex = checked(latex),
                    text = checked(rawText(data.opt("text/plain"))),
                    isResult = isResult,
                )
            }
        }
        if (hint.isBlank() || hint == "markdown") {
            val markdown = rawText(data.opt("text/markdown"))
            if (markdown.isNotBlank()) {
                return PythonOutput(type = "markdown", text = checked(markdown), isResult = isResult)
            }
        }
        val plain = rawText(data.opt("text/plain"))
        if (plain.isNotBlank()) {
            return when (hint) {
                "markdown" -> PythonOutput(type = "markdown", text = checked(plain), isResult = isResult)
                "latex" -> PythonOutput(type = "latex", latex = checked(plain), isResult = isResult)
                else -> PythonOutput(type = "text", text = checked(plain), isResult = isResult)
            }
        }
        val html = rawText(data.opt("text/html"))
        if (html.isNotBlank()) {
            val text = htmlToText(html)
            if (text.isNotBlank()) return PythonOutput(type = "text", text = checked(text), isResult = isResult)
        }
        return null
    }

    private fun parseTable(xnotes: JSONObject, data: JSONObject, isResult: Boolean): PythonOutput? {
        val colsJson = xnotes.optJSONArray("columns") ?: return null
        if (colsJson.length() > MAX_TABLE_COLS) throw JupyterNotebookException(Error.LIMIT_EXCEEDED)
        val columns = List(colsJson.length()) { i -> valueText(colsJson.opt(i)) }
        val rowsJson = xnotes.optJSONArray("rows") ?: JSONArray()
        if (rowsJson.length() > MAX_TABLE_ROWS) throw JupyterNotebookException(Error.LIMIT_EXCEEDED)
        val rows = ArrayList<List<String>>()
        var cellCount = 0
        for (r in 0 until rowsJson.length()) {
            val row = rowsJson.optJSONArray(r) ?: continue
            if (row.length() > MAX_TABLE_COLS) throw JupyterNotebookException(Error.LIMIT_EXCEEDED)
            cellCount += row.length()
            if (cellCount > MAX_TABLE_CELLS) throw JupyterNotebookException(Error.LIMIT_EXCEEDED)
            rows.add(List(row.length()) { c -> valueText(row.opt(c)) })
        }
        val totalRows = maxOf(rows.size, nonNegativeInt(xnotes.opt("totalRows")))
        // Still validate the fallback text so oversized metadata fails consistently.
        checked(rawText(data.opt("text/plain")))
        return PythonOutput(
            type = "table",
            columns = columns,
            rows = rows,
            totalRows = totalRows,
            isResult = isResult,
        )
    }

    private fun imageMimeKey(data: JSONObject): String? {
        val preferred = listOf("image/png", "image/jpeg", "image/webp", "image/gif", "image/bmp")
        for (key in preferred) if (data.has(key)) return key
        val keys = data.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (key.startsWith("image/") && key != "image/svg+xml") return key
        }
        return null
    }

    private fun parseSource(value: Any?): String = when (value) {
        null, JSONObject.NULL -> ""
        is String -> checked(value)
        is JSONArray -> {
            val builder = StringBuilder()
            for (i in 0 until value.length()) {
                val line = value.opt(i)
                if (line !is String) throw JupyterNotebookException(Error.INVALID_CELL)
                if (builder.length + line.length > MAX_TEXT_CHARS) throw JupyterNotebookException(Error.TOO_LARGE)
                builder.append(line)
            }
            builder.toString()
        }
        else -> throw JupyterNotebookException(Error.INVALID_CELL)
    }

    private fun rawText(value: Any?): String = when (value) {
        null, JSONObject.NULL -> ""
        is String -> value
        is JSONArray -> textValue(value)
        else -> value.toString()
    }

    private fun textValue(value: Any?): String = when (value) {
        null, JSONObject.NULL -> ""
        is String -> value
        is JSONArray -> buildString {
            for (i in 0 until value.length()) {
                val item = value.opt(i)
                if (item != null && item != JSONObject.NULL) append(item as? String ?: item.toString())
            }
        }
        else -> value.toString()
    }

    private fun checked(text: String): String {
        if (text.length > MAX_TEXT_CHARS) throw JupyterNotebookException(Error.TOO_LARGE)
        return text
    }

    private fun checkedAppend(current: String, addition: String): String {
        if (current.length + addition.length > MAX_TEXT_CHARS) throw JupyterNotebookException(Error.TOO_LARGE)
        return current + addition
    }

    private fun nonNegativeInt(value: Any?): Int = when (value) {
        is Number -> value.toInt()
        is String -> value.trim().toIntOrNull()
        else -> null
    }?.takeIf { it > 0 } ?: 0

    private fun valueText(value: Any?): String = when {
        value == null || value == JSONObject.NULL -> "null"
        value is Double && value.isFinite() && value == Math.rint(value) && kotlin.math.abs(value) < 1e15 -> value.toLong().toString()
        value is Float && value.isFinite() && value == Math.rint(value.toDouble()).toFloat() && kotlin.math.abs(value) < 1e7f -> value.toLong().toString()
        value is JSONArray -> (0 until value.length()).joinToString(", ", "[", "]") { valueText(value.opt(it)) }
        else -> value.toString()
    }

    private fun htmlToText(html: String): String = html
        .replace(BREAK_PATTERN, "\n")
        .replace(BLOCK_END_PATTERN, "\n")
        .replace(TAG_PATTERN, "")
        .replace("&nbsp;", " ")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&amp;", "&")
        .trim()

    private fun newCellId(usedIds: MutableSet<String>): String {
        var id = UUID.randomUUID().toString()
        while (!usedIds.add(id)) id = UUID.randomUUID().toString()
        return id
    }

    // ------------------------------------------------------------------------ serialize

    private fun exportCellId(raw: String, index: Int, usedIds: MutableSet<String>): String {
        var base = raw.filter { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '-' || it == '_' }.take(64)
        if (base.isEmpty()) base = "cell-${index + 1}"
        var candidate = base
        var suffix = 1
        while (!usedIds.add(candidate)) {
            suffix++
            val tail = "-$suffix"
            candidate = base.take(64 - tail.length) + tail
        }
        return candidate
    }

    private fun linesArray(text: String): JSONArray {
        val lines = JSONArray()
        if (text.isEmpty()) return lines
        var start = 0
        for (i in text.indices) {
            if (text[i] == '\n') {
                lines.put(text.substring(start, i + 1))
                start = i + 1
            }
        }
        if (start < text.length) lines.put(text.substring(start))
        return lines
    }

    private fun streamOutput(name: String, text: String): JSONObject = JSONObject()
        .put("name", name)
        .put("output_type", "stream")
        .put("text", linesArray(text))

    private fun errorOutput(error: String, traceback: String): JSONObject {
        val trimmed = error.trim()
        val split = trimmed.indexOf(": ")
        val ename = if (split > 0) trimmed.substring(0, split) else trimmed.ifEmpty { "PythonError" }
        val evalue = if (split > 0) trimmed.substring(split + 2) else ""
        return JSONObject()
            .put("output_type", "error")
            .put("ename", ename)
            .put("evalue", evalue)
            .put("traceback", linesArray(traceback.ifBlank { error }))
    }

    private fun outputJson(cell: NotebookCell, output: PythonOutput): JSONObject {
        if (output.type == "error") {
            val error = output.text.ifBlank { output.source.ifBlank { "Execution error" } }
            return errorOutput(error, output.source)
        }
        val data = JSONObject()
        val metadata = JSONObject()
        val xnotes = JSONObject()
        when (output.type) {
            "latex" -> {
                data.put("text/latex", output.latex)
                if (output.text.isNotEmpty()) data.put("text/plain", output.text)
                xnotes.put("type", "latex")
            }
            "markdown" -> {
                data.put("text/markdown", output.text)
                data.put("text/plain", output.text)
                xnotes.put("type", "markdown")
            }
            "table" -> {
                data.put("text/plain", tableText(output))
                xnotes.put("type", "table")
                xnotes.put("columns", JSONArray(output.columns))
                xnotes.put("rows", JSONArray(output.rows.map { JSONArray(it) }))
                xnotes.put("totalRows", maxOf(output.totalRows, output.rows.size))
            }
            "image" -> {
                val mime = output.mime.takeIf { it.startsWith("image/") } ?: "image/png"
                data.put(mime, output.imageBase64)
                xnotes.put("type", "image")
                xnotes.put("width", output.width)
                xnotes.put("height", output.height)
            }
            else -> {
                data.put("text/plain", output.text)
                xnotes.put("type", "text")
            }
        }
        metadata.put(XNOTES_KEY, xnotes)
        val outputType = if (output.isResult) "execute_result" else "display_data"
        val result = JSONObject()
            .put("output_type", outputType)
            .put("data", data)
            .put("metadata", metadata)
        if (outputType == "execute_result") {
            result.put("execution_count", if (cell.execCount > 0) cell.execCount else JSONObject.NULL)
        }
        return result
    }

    private fun tableText(output: PythonOutput): String = buildString {
        append(output.columns.joinToString("\t"))
        for (row in output.rows) {
            append('\n')
            append(row.joinToString("\t"))
        }
    }.take(MAX_TEXT_CHARS)
}
