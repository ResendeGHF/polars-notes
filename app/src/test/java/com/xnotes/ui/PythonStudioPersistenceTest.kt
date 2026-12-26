package com.xnotes.ui

import com.xnotes.core.FakeImageCodec
import com.xnotes.core.FakeTextMeasurer
import com.xnotes.core.geometry.Rect
import com.xnotes.core.model.Document
import com.xnotes.core.model.MathStudioInstanceItem
import com.xnotes.core.model.Page
import com.xnotes.core.infinite.InfiniteDocument
import com.xnotes.format.CanvasCodec
import com.xnotes.format.DocumentCodec
import com.xnotes.python.KernelVariable
import com.xnotes.python.NotebookCell
import com.xnotes.python.PythonNotebookState
import com.xnotes.python.PythonOutput
import com.xnotes.python.SandboxFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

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

    @Test fun newInstanceStartsFreshAndNeverInheritsRegularStudio() {
        val regularJson = """{"v":1,"tab":"PYTHON","python":{"v":1,"allowBackground":false,"cells":[{"id":"regular","code":"secret = 1"}],"variables":[],"files":[]}}"""
        val ownJson = """{"v":1,"tab":"MATRIX","matrix":{"input":"M","entries":[{"name":"M","rows":1,"cols":1,"cells":[["7"]]}]}}"""
        // A brand-new instance has an empty snapshot → null initial data, never the note studio's JSON.
        assertNull(MathStudioData.initialSnapshot(instance = true, instanceJson = "", noteJson = regularJson))
        assertNull(MathStudioData.initialSnapshot(instance = true, instanceJson = null, noteJson = regularJson))
        // An existing instance restores only its own snapshot.
        assertEquals(ownJson, MathStudioData.initialSnapshot(instance = true, instanceJson = ownJson, noteJson = regularJson))
        // The regular note studio still restores the note snapshot.
        assertEquals(regularJson, MathStudioData.initialSnapshot(instance = false, instanceJson = ownJson, noteJson = regularJson))
    }

    @Test fun twoInstancesAndRegularStudioPersistSeparatelyInsideTheNote() {
        fun studioWithMatrixAndPython(name: String, matrixName: String): Studio = Studio().apply {
            matrix.entries.first().name = matrixName
            matrix.entries.first().setCell(0, 0, "1")
            matrix.entries.first().setCell(1, 0, "2")
            matrix.entries.first().setCell(0, 1, "3")
            matrix.entries.first().setCell(1, 1, "4")
            python.cells.add(NotebookCell(id = "cell-$name", code = "note = '$name'"))
            python.files.add(SandboxFile("$name.csv", 2, "text/csv", "eA=="))
        }
        val regular = studioWithMatrixAndPython("regular", "R")
        val first = studioWithMatrixAndPython("first", "A")
        val second = studioWithMatrixAndPython("second", "B")
        val regularJson = capture(regular, "PYTHON")
        val firstJson = capture(first, "MATRIX")
        val secondJson = capture(second, "PYTHON")
        val itemA = MathStudioInstanceItem(Rect(10.0, 20.0, 48.0, 48.0), "A", studioJson = firstJson)
        val itemB = MathStudioInstanceItem(Rect(80.0, 20.0, 48.0, 48.0), "B", studioJson = secondJson)
        assertTrue(itemA.workspaceKey != itemB.workspaceKey)
        val doc = Document(mutableListOf(Page(400.0, 600.0, mutableListOf(itemA, itemB))))
        doc.mathStudioJson = regularJson
        val codec = DocumentCodec(FakeImageCodec(), FakeTextMeasurer())
        val bytes = ByteArrayOutputStream().also { codec.write(doc, it) }.toByteArray()
        val back = ByteArrayInputStream(bytes).use { codec.read(it, pdfDir = null, imageDir = null) }
        assertEquals(regularJson, back.mathStudioJson)
        val backItems = back.pages.single().items.filterIsInstance<MathStudioInstanceItem>()
        assertEquals(2, backItems.size)
        assertEquals(firstJson, backItems[0].studioJson)
        assertEquals(secondJson, backItems[1].studioJson)
        // Restoring each workspace yields its own Matrix and Python data, never the regular one.
        val restoredRegular = Studio().also { assertEquals("PYTHON", restore(regularJson, it)) }
        val restoredA = Studio().also { assertEquals("MATRIX", restore(firstJson, it)) }
        val restoredB = Studio().also { assertEquals("PYTHON", restore(secondJson, it)) }
        assertEquals("R", restoredRegular.matrix.entries.first().name)
        assertEquals("cell-regular", restoredRegular.python.cells.single().id)
        assertEquals("A", restoredA.matrix.entries.first().name)
        assertEquals("cell-first", restoredA.python.cells.single().id)
        assertEquals("B", restoredB.matrix.entries.first().name)
        assertEquals("cell-second", restoredB.python.cells.single().id)
    }

    @Test fun canvasNoteInstancesKeepTheirOwnStudioSnapshots() {
        val one = Studio().apply {
            python.cells.add(NotebookCell(id = "c1", code = "x = 1"))
            matrix.entries.first().name = "ONE"
        }
        val two = Studio().apply {
            python.cells.add(NotebookCell(id = "c2", code = "x = 2"))
            matrix.entries.first().name = "TWO"
        }
        val jsonOne = capture(one, "PYTHON")
        val jsonTwo = capture(two, "MATRIX")
        val doc = InfiniteDocument()
        doc.addAll(
            listOf(
                MathStudioInstanceItem(Rect(10.0, 10.0, 48.0, 48.0), "One", studioJson = jsonOne),
                MathStudioInstanceItem(Rect(70.0, 10.0, 48.0, 48.0), "Two", studioJson = jsonTwo),
            ),
        )
        val codec = CanvasCodec(FakeImageCodec(), FakeTextMeasurer())
        val bytes = ByteArrayOutputStream().also { codec.write(doc, it) }.toByteArray()
        val back = ByteArrayInputStream(bytes).use { codec.read(it, imageDir = null) }
        val items = back.items.filterIsInstance<MathStudioInstanceItem>()
        assertEquals(listOf(jsonOne, jsonTwo), items.map { it.studioJson })
        val restoredOne = Studio().also { restore(items[0].studioJson, it); assertEquals("c1", it.python.cells.single().id); assertEquals("ONE", it.matrix.entries.first().name) }
        val restoredTwo = Studio().also { restore(items[1].studioJson, it); assertEquals("c2", it.python.cells.single().id); assertEquals("TWO", it.matrix.entries.first().name) }
        assertTrue(restoredOne.python.cells.single().code != restoredTwo.python.cells.single().code)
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
