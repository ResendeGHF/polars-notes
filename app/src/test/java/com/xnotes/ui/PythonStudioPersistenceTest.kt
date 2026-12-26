package com.xnotes.ui

import com.xnotes.python.KernelVariable
import com.xnotes.python.NotebookCell
import com.xnotes.python.PythonNotebookState
import com.xnotes.python.PythonOutput
import com.xnotes.python.SandboxFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Python Notebook lives inside Math Studio's per-note/instance snapshot. */
class PythonStudioPersistenceTest {
    private class Studio {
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

    private fun capture(s: Studio, tab: String): String =
        MathStudioData.capture(
            tab, s.calculator, s.solver, s.plot2d, s.plot3d, s.fields,
            s.calculus, s.symbolic, s.units, s.data, s.matrix, s.python,
        )

    private fun restore(json: String, s: Studio): String? =
        MathStudioData.restore(
            json, s.calculator, s.solver, s.plot2d, s.plot3d, s.fields,
            s.calculus, s.symbolic, s.units, s.data, s.matrix, s.python,
        )

    @Test fun pythonCellsOutputsAndFilesTravelInsideTheNoteSnapshot() {
        val a = Studio()
        a.python.allowBackground = true
        a.python.cells.add(
            NotebookCell(
                id = "c1",
                code = "import polars as pl\ndf = pl.read_csv('data.csv')\ndf",
                outputs = listOf(
                    PythonOutput(
                        type = "table",
                        columns = listOf("x", "y"),
                        rows = listOf(listOf("1", "2")),
                        totalRows = 50,
                    ),
                    PythonOutput(type = "latex", latex = "x^2", text = "x**2"),
                    PythonOutput(type = "image", imageBase64 = "iVBORw0KGgo=", width = 640, height = 480),
                ),
                execCount = 7,
                durationMs = 88,
            ),
        )
        a.python.variables = listOf(KernelVariable("df", "DataFrame", "50×2", "array", "polars"))
        a.python.files.add(SandboxFile("data.csv", 7, "text/csv", "eCx5CjEsMgo="))

        val json = capture(a, "PYTHON")
        val b = Studio()
        assertEquals("PYTHON", restore(json, b))
        assertTrue(b.python.allowBackground)
        val cell = b.python.cells.single()
        assertEquals("c1", cell.id)
        assertEquals(7, cell.execCount)
        assertEquals("polars", b.python.variables.single().module)
        assertEquals("data.csv", b.python.files.single().name)
        assertEquals(3, cell.outputs.size)
        assertEquals("table", cell.outputs[0].type)
        assertEquals(50, cell.outputs[0].totalRows)
        assertEquals("x^2", cell.outputs[1].latex)
        assertEquals(640, cell.outputs[2].width)
        // Cached execution state is never left marked in-flight after restore.
        assertFalse(cell.running)
        assertFalse(cell.queued)
    }

    @Test fun noteAndInstanceSnapshotsRemainIsolated() {
        val noteA = Studio().apply {
            python.cells.add(NotebookCell(id = "a", code = "secret = 'A'"))
            python.files.add(SandboxFile("a.csv", 1, "text/csv", "YQ=="))
        }
        val noteB = Studio().apply {
            python.cells.add(NotebookCell(id = "b", code = "secret = 'B'"))
        }
        val instance = Studio().apply {
            python.cells.add(NotebookCell(id = "i", code = "secret = 'instance'"))
        }
        val jsonA = capture(noteA, "PYTHON")
        val jsonB = capture(noteB, "CALCULATOR")
        val jsonI = capture(instance, "PYTHON")
        val restoredA = Studio()
        val restoredB = Studio()
        val restoredI = Studio()
        assertEquals("PYTHON", restore(jsonA, restoredA))
        assertEquals("CALCULATOR", restore(jsonB, restoredB))
        assertEquals("PYTHON", restore(jsonI, restoredI))
        assertEquals("secret = 'A'", restoredA.python.cells.single().code)
        assertEquals("secret = 'B'", restoredB.python.cells.single().code)
        assertEquals("secret = 'instance'", restoredI.python.cells.single().code)
        assertEquals(1, restoredA.python.files.size)
        assertTrue(restoredB.python.files.isEmpty())
        assertTrue(restoredB.python.cells.none { it.id == "a" })
    }
}
