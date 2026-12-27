package com.xnotes.python

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class JupyterNotebookTest {
    private fun text(value: Any?): String = when (value) {
        null, JSONObject.NULL -> ""
        is String -> value
        is JSONArray -> buildString {
            for (i in 0 until value.length()) append(value.optString(i, ""))
        }
        else -> value.toString()
    }

    private fun assertJupyterError(expected: JupyterNotebook.Error, block: () -> Unit) {
        try {
            block()
            fail("Expected JupyterNotebookException($expected)")
        } catch (e: JupyterNotebook.JupyterNotebookException) {
            assertEquals(expected, e.error)
        }
    }

    @Test fun exportsValidNbformat4NotebookWithRichOutputs() {
        val cells = listOf(
            NotebookCell(id = "md-1", code = "# Title\n\nBody", kind = KIND_MARKDOWN),
            NotebookCell(
                id = "code-1",
                code = "print('hi')\n2 + 2",
                outputs = listOf(
                    PythonOutput("text", text = "4", isResult = true),
                    PythonOutput("latex", latex = "x^{2}", text = "x**2"),
                    PythonOutput("markdown", text = "**bold**"),
                    PythonOutput(
                        "table",
                        columns = listOf("a", "b"),
                        rows = listOf(listOf("1", "2")),
                        totalRows = 5,
                    ),
                    PythonOutput(
                        "image",
                        imageBase64 = "iVBORw0KGgo=",
                        mime = "image/png",
                        width = 320,
                        height = 200,
                    ),
                ),
                execCount = 3,
                stdout = "hi\n",
                stderr = "warn\n",
                error = "ValueError: bad",
                traceback = "Traceback...\nValueError: bad",
            ),
        )

        val root = JSONObject(JupyterNotebook.serialize(cells))
        assertEquals(4, root.getInt("nbformat"))
        assertEquals(5, root.getInt("nbformat_minor"))
        assertEquals("python", root.getJSONObject("metadata").getJSONObject("kernelspec").getString("language"))
        val array = root.getJSONArray("cells")
        assertEquals(2, array.length())

        val markdown = array.getJSONObject(0)
        assertEquals("markdown", markdown.getString("cell_type"))
        assertEquals("md-1", markdown.getString("id"))
        assertEquals("# Title\n\nBody", text(markdown.get("source")))
        assertFalse(markdown.has("outputs"))
        assertFalse(markdown.has("execution_count"))

        val code = array.getJSONObject(1)
        assertEquals("code", code.getString("cell_type"))
        assertEquals("code-1", code.getString("id"))
        assertEquals(3, code.getInt("execution_count"))
        assertEquals("print('hi')\n2 + 2", text(code.get("source")))
        val outputs = code.getJSONArray("outputs")
        assertEquals(8, outputs.length())
        assertEquals("stream", outputs.getJSONObject(0).getString("output_type"))
        assertEquals("stdout", outputs.getJSONObject(0).getString("name"))
        assertEquals("hi\n", text(outputs.getJSONObject(0).get("text")))
        assertEquals("stderr", outputs.getJSONObject(1).getString("name"))

        val result = outputs.getJSONObject(2)
        assertEquals("execute_result", result.getString("output_type"))
        assertEquals("4", text(result.getJSONObject("data").get("text/plain")))
        assertEquals("text", result.getJSONObject("metadata").getJSONObject("xnotes").getString("type"))

        val latex = outputs.getJSONObject(3)
        assertEquals("x^{2}", text(latex.getJSONObject("data").get("text/latex")))
        assertEquals("x**2", text(latex.getJSONObject("data").get("text/plain")))

        val markdownOutput = outputs.getJSONObject(4)
        assertEquals("**bold**", text(markdownOutput.getJSONObject("data").get("text/markdown")))

        val table = outputs.getJSONObject(5)
        val tableMeta = table.getJSONObject("metadata").getJSONObject("xnotes")
        assertEquals("table", tableMeta.getString("type"))
        assertEquals(5, tableMeta.getInt("totalRows"))
        assertEquals("2", tableMeta.getJSONArray("rows").getJSONArray(0).getString(1))
        assertTrue(text(table.getJSONObject("data").get("text/plain")).contains("a\tb"))

        val image = outputs.getJSONObject(6)
        assertEquals("iVBORw0KGgo=", image.getJSONObject("data").getString("image/png"))
        val imageMeta = image.getJSONObject("metadata").getJSONObject("xnotes")
        assertEquals(320, imageMeta.getInt("width"))

        val error = outputs.getJSONObject(7)
        assertEquals("error", error.getString("output_type"))
        assertEquals("ValueError", error.getString("ename"))
        assertEquals("bad", error.getString("evalue"))
        assertEquals("Traceback...\nValueError: bad", text(error.get("traceback")))
    }

    @Test fun roundTripPreservesCellsAndRichOutputs() {
        val cells = listOf(
            NotebookCell(id = "md-a", code = "# Notes\n\nSome **text**", kind = KIND_MARKDOWN),
            NotebookCell(
                id = "code-a",
                code = "import polars as pl\ndf",
                outputs = listOf(
                    PythonOutput("text", text = "result text", isResult = true),
                    PythonOutput("text", text = "display text", isResult = false),
                    PythonOutput("latex", latex = "\\frac{1}{2}", text = "1/2"),
                    PythonOutput("markdown", text = "## Result"),
                    PythonOutput(
                        "table",
                        columns = listOf("x", "y"),
                        rows = listOf(listOf("1", "2"), listOf("3", "4")),
                        totalRows = 12,
                    ),
                    PythonOutput(
                        "image",
                        imageBase64 = "iVBORw0KGgo=",
                        mime = "image/png",
                        width = 640,
                        height = 480,
                    ),
                ),
                execCount = 9,
                stdout = "hello\nworld\n",
                stderr = "warning\n",
                error = "ZeroDivisionError: division by zero",
                traceback = "Traceback (most recent call last):\nZeroDivisionError: division by zero",
            ),
        )

        val restored = JupyterNotebook.parse(JupyterNotebook.serialize(cells))
        assertEquals(2, restored.size)
        val markdown = restored[0]
        assertEquals("md-a", markdown.id)
        assertEquals(KIND_MARKDOWN, markdown.kind)
        assertEquals("# Notes\n\nSome **text**", markdown.code)

        val code = restored[1]
        assertEquals("code-a", code.id)
        assertEquals(KIND_CODE, code.kind)
        assertEquals("import polars as pl\ndf", code.code)
        assertEquals(9, code.execCount)
        assertEquals("hello\nworld\n", code.stdout)
        assertEquals("warning\n", code.stderr)
        assertEquals("ZeroDivisionError: division by zero", code.error)
        assertEquals("Traceback (most recent call last):\nZeroDivisionError: division by zero", code.traceback)
        assertEquals(6, code.outputs.size)

        assertEquals("text", code.outputs[0].type)
        assertTrue(code.outputs[0].isResult)
        assertEquals("result text", code.outputs[0].text)
        assertFalse(code.outputs[1].isResult)
        assertEquals("display text", code.outputs[1].text)
        assertEquals("latex", code.outputs[2].type)
        assertEquals("\\frac{1}{2}", code.outputs[2].latex)
        assertEquals("1/2", code.outputs[2].text)
        assertEquals("markdown", code.outputs[3].type)
        assertEquals("## Result", code.outputs[3].text)
        assertEquals("table", code.outputs[4].type)
        assertEquals(listOf("x", "y"), code.outputs[4].columns)
        assertEquals(listOf(listOf("1", "2"), listOf("3", "4")), code.outputs[4].rows)
        assertEquals(12, code.outputs[4].totalRows)
        assertEquals("image", code.outputs[5].type)
        assertEquals("iVBORw0KGgo=", code.outputs[5].imageBase64)
        assertEquals("image/png", code.outputs[5].mime)
        assertEquals(640, code.outputs[5].width)
        assertEquals(480, code.outputs[5].height)
    }

    @Test fun importsStringAndArraySourcesStreamsImagesAndErrors() {
        val notebook = """
            {
              "nbformat": 4,
              "nbformat_minor": 5,
              "metadata": {},
              "cells": [
                {
                  "cell_type": "markdown",
                  "id": "md",
                  "metadata": {},
                  "source": "# Hello\nWorld"
                },
                {
                  "cell_type": "code",
                  "id": "code",
                  "metadata": {},
                  "execution_count": 7,
                  "source": ["import math\n", "math.sqrt(9)"],
                  "outputs": [
                    {"output_type": "stream", "name": "stdout", "text": ["a\n", "b\n"]},
                    {"output_type": "stream", "name": "stderr", "text": "oops\n"},
                    {
                      "output_type": "execute_result",
                      "execution_count": 7,
                      "metadata": {},
                      "data": {"text/plain": "3.0", "text/latex": "3.0"}
                    },
                    {
                      "output_type": "display_data",
                      "metadata": {},
                      "data": {"image/png": "iVBORw0KGgo="}
                    },
                    {
                      "output_type": "display_data",
                      "metadata": {},
                      "data": {"text/markdown": "**bold**"}
                    },
                    {
                      "output_type": "display_data",
                      "metadata": {},
                      "data": {"text/html": "<p><b>html</b> result</p>"}
                    },
                    {
                      "output_type": "error",
                      "ename": "ZeroDivisionError",
                      "evalue": "division by zero",
                      "traceback": ["line1\n", "line2"]
                    }
                  ]
                },
                {
                  "cell_type": "raw",
                  "id": "md",
                  "metadata": {},
                  "source": ["raw text"]
                },
                {
                  "cell_type": "code",
                  "metadata": {},
                  "source": "x = 1",
                  "outputs": []
                }
              ]
            }
        """.trimIndent()

        val cells = JupyterNotebook.parse("\uFEFF$notebook")
        assertEquals(4, cells.size)

        val markdown = cells[0]
        assertEquals("md", markdown.id)
        assertEquals(KIND_MARKDOWN, markdown.kind)
        assertEquals("# Hello\nWorld", markdown.code)
        assertTrue(markdown.outputs.isEmpty())

        val code = cells[1]
        assertEquals("code", code.id)
        assertEquals(KIND_CODE, code.kind)
        assertEquals("import math\nmath.sqrt(9)", code.code)
        assertEquals(7, code.execCount)
        assertEquals("a\nb\n", code.stdout)
        assertEquals("oops\n", code.stderr)
        assertEquals("ZeroDivisionError: division by zero", code.error)
        assertEquals("line1\nline2", code.traceback)
        assertEquals(4, code.outputs.size)
        assertEquals("latex", code.outputs[0].type)
        assertEquals("3.0", code.outputs[0].latex)
        assertEquals("3.0", code.outputs[0].text)
        assertTrue(code.outputs[0].isResult)
        assertEquals("image", code.outputs[1].type)
        assertEquals("iVBORw0KGgo=", code.outputs[1].imageBase64)
        assertEquals("markdown", code.outputs[2].type)
        assertEquals("**bold**", code.outputs[2].text)
        assertEquals("text", code.outputs[3].type)
        assertEquals("html result", code.outputs[3].text)

        val raw = cells[2]
        assertEquals(KIND_MARKDOWN, raw.kind)
        assertEquals("raw text", raw.code)
        assertNotEquals("md", raw.id)

        val last = cells[3]
        assertEquals("x = 1", last.code)
        assertTrue(last.id.isNotBlank())
        assertTrue(last.id != "md" && last.id != "code" && last.id != raw.id)
    }

    @Test fun emptyNotebookImportsWithoutInventingCellsButStateKeepsOne() {
        val parsed = JupyterNotebook.parse("""{"nbformat":4,"nbformat_minor":5,"metadata":{},"cells":[]}""")
        assertTrue(parsed.isEmpty())

        val state = PythonNotebookState()
        state.cells.add(NotebookCell(id = "old", code = "old = 1"))
        state.variables = listOf(KernelVariable("old", "int", "", "1"))
        state.files.add(SandboxFile("data.csv", 1, "text/csv", "YQ=="))
        state.replaceCells(parsed)
        assertEquals(1, state.cells.size)
        assertEquals("", state.cells.single().code)
        assertEquals("old", state.variables.single().name)
        assertEquals("data.csv", state.files.single().name)
    }

    @Test fun malformedLegacyAndOversizedNotebooksAreRejected() {
        assertJupyterError(JupyterNotebook.Error.INVALID_JSON) { JupyterNotebook.parse("not json") }
        assertJupyterError(JupyterNotebook.Error.NOT_NOTEBOOK) { JupyterNotebook.parse("{}") }
        assertJupyterError(JupyterNotebook.Error.UNSUPPORTED_VERSION) {
            JupyterNotebook.parse("""{"nbformat":3,"worksheets":[]}""")
        }
        assertJupyterError(JupyterNotebook.Error.NOT_NOTEBOOK) {
            JupyterNotebook.parse("""{"nbformat":4,"cells":{}}""")
        }
        assertJupyterError(JupyterNotebook.Error.INVALID_CELL) {
            JupyterNotebook.parse("""{"nbformat":4,"cells":[{"cell_type":"mystery","source":""}]}""")
        }
        assertJupyterError(JupyterNotebook.Error.INVALID_CELL) {
            JupyterNotebook.parse("""{"nbformat":4,"cells":[{"cell_type":"markdown","source":12}]}""")
        }
        assertJupyterError(JupyterNotebook.Error.INVALID_CELL) {
            JupyterNotebook.parse("""{"nbformat":4,"cells":[{"cell_type":"code","source":"x","outputs":{}}]}""")
        }
        val hugeSource = "a".repeat(JupyterNotebook.MAX_TEXT_CHARS + 1)
        val huge = JSONObject()
            .put("nbformat", 4)
            .put("cells", JSONArray().put(JSONObject().put("cell_type", "markdown").put("source", hugeSource)))
            .toString()
        assertJupyterError(JupyterNotebook.Error.TOO_LARGE) { JupyterNotebook.parse(huge) }

        val tooManyCells = JSONArray()
        repeat(JupyterNotebook.MAX_CELLS + 1) {
            tooManyCells.put(JSONObject().put("cell_type", "markdown").put("source", "x"))
        }
        assertJupyterError(JupyterNotebook.Error.LIMIT_EXCEEDED) {
            JupyterNotebook.parse(JSONObject().put("nbformat", 4).put("cells", tooManyCells).toString())
        }

        val tooManyOutputs = JSONArray()
        repeat(JupyterNotebook.MAX_OUTPUTS_PER_CELL + 1) {
            tooManyOutputs.put(
                JSONObject()
                    .put("output_type", "display_data")
                    .put("metadata", JSONObject())
                    .put("data", JSONObject().put("text/plain", "x")),
            )
        }
        val codeCell = JSONObject()
            .put("cell_type", "code")
            .put("source", "x")
            .put("outputs", tooManyOutputs)
        assertJupyterError(JupyterNotebook.Error.LIMIT_EXCEEDED) {
            JupyterNotebook.parse(JSONObject().put("nbformat", 4).put("cells", JSONArray().put(codeCell)).toString())
        }
    }

    @Test fun exportFileNameSanitizesTitleAndKeepsOneExtension() {
        assertEquals("notebook.ipynb", JupyterNotebook.exportFileName("   "))
        assertEquals("Lab Notes.ipynb", JupyterNotebook.exportFileName("Lab Notes"))
        assertEquals("Lab Notes.ipynb", JupyterNotebook.exportFileName("Lab Notes.ipynb"))
        assertEquals("A_B_C_.ipynb", JupyterNotebook.exportFileName("A/B:C?"))
        assertFalse(JupyterNotebook.exportFileName("../secret").contains('/'))
    }
}
