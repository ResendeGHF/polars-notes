package com.xnotes.ui

import com.xnotes.math.MatrixEvalValue
import com.xnotes.math.MatrixObject
import com.xnotes.math.MatrixScalar
import com.xnotes.settings.Preferences
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MathStudioVlmTest {
    private fun context(
        states: MathStudioStates = MathStudioStates(),
        callbacks: MathStudioCallbacks = MathStudioCallbacks(),
    ) = MathStudioApiContext(
        calculator = states.calculator,
        solver = states.solver,
        plot2d = states.plot2d,
        plot3d = states.plot3d,
        fields = states.fields,
        calculus = states.calculus,
        symbolic = states.symbolic,
        units = states.units,
        data = states.data,
        matrix = states.matrix,
        python = states.python,
        noteKey = "test",
        noteTitle = "Test",
        graphTheme = GraphTheme(0, 0, 0, 0, 0, 0, 0, listOf(0)),
        callbacks = callbacks,
    )

    @Test fun catalogueCoversEveryPaneWithUniqueNames() {
        val panes = MathStudioCatalog.panes()
        assertTrue(panes.containsAll(listOf(
            "Calculator", "Solver", "Graph 2D", "Graph 3D", "Fields", "Calculus",
            "Symbolic", "Units", "Data lab", "Matrix", "Python", "Catalog",
        )))
        val names = MathStudioCatalog.all.map { it.name }
        assertEquals(names.size, names.toSet().size)
        assertTrue(names.all { it.startsWith("math_") })
        val pythonNames = MathStudioCatalog.specsForPane("Python").map { it.name }
        assertTrue(pythonNames.containsAll(listOf(
            "math_python_start_engine", "math_python_stop_engine",
            "math_python_run_cell", "math_python_run_all",
        )))
    }

    @Test fun securePolicyDefaultsToAskAndPersistsChoices() {
        val defaults = Preferences()
        assertEquals("ask", MathStudioCatalog.policy(defaults, MathStudioCatalog.all.first().name))
        val p = defaults.copy(vlmToolPolicies = mapOf("math_python_stop_engine" to "deny"))
        val back = Preferences.fromJson(p.toJson())
        assertEquals("deny", MathStudioCatalog.policy(back, "math_python_stop_engine"))
        assertEquals("ask", MathStudioCatalog.policy(back, "math_python_run_cell"))
    }

    @Test fun calculatorUnitsAndMatrixActionsRunThroughApi() = runBlocking {
        val states = MathStudioStates()
        val ctx = context(states)
        val calc = MathStudioApi.execute(
            "math_calculator_evaluate",
            JSONObject().put("expression", "2+3*4"),
            ctx,
        )
        assertTrue(calc.payload.optBoolean("ok"))
        assertEquals("14", calc.payload.optString("result"))
        assertTrue(calc.changed)

        val convert = MathStudioApi.execute(
            "math_units_convert",
            JSONObject().put("value", "1").put("from", "m").put("to", "cm"),
            ctx,
        )
        assertTrue(convert.payload.optBoolean("ok"))
        assertEquals(100.0, convert.payload.optDouble("result"), 1e-9)

        val add = MathStudioApi.execute(
            "math_matrix_add",
            JSONObject().put("name", "M").put("cells", JSONArray().put(JSONArray().put("1").put("2")).put(JSONArray().put("3").put("4"))),
            ctx,
        )
        assertTrue(add.payload.optBoolean("ok"))
        assertEquals("M", add.payload.optString("name"))
        val eval = MathStudioApi.execute(
            "math_matrix_evaluate",
            JSONObject().put("expression", "det(M)"),
            ctx,
        )
        assertTrue(eval.payload.optBoolean("ok"))
        assertTrue(eval.payload.optString("result").contains("-2"))
    }

    @Test fun matrixInsertResultPlacesCurrentMatrixOrScalarThroughCallback() = runBlocking {
        val states = MathStudioStates()
        var placed: MatrixEvalValue? = null
        var placedFractions = false
        val ctx = context(states, MathStudioCallbacks(placeMatrix = { value, fractions ->
            placed = value
            placedFractions = fractions
            true
        }))
        val table = MathStudioApi.execute(
            "math_matrix_insert_result",
            JSONObject().put("expression", "A + A").put("fractions", true),
            ctx,
        )
        assertTrue(table.payload.optBoolean("ok"))
        assertTrue(table.payload.optBoolean("inserted"))
        assertTrue(placed is MatrixObject)
        assertEquals(2, (placed as MatrixObject).matrix.cols)
        assertTrue(placedFractions)

        val number = MathStudioApi.execute(
            "math_matrix_insert_result",
            JSONObject().put("expression", "det(A)"),
            ctx,
        )
        assertTrue(number.payload.optBoolean("ok"))
        assertTrue(placed is MatrixScalar)
    }

    @Test fun symbolicActionReturnsPlainAndLatexResult() = runBlocking {
        val states = MathStudioStates()
        val result = MathStudioApi.execute(
            "math_symbolic_compute",
            JSONObject().put("operation", "derivative").put("expression", "x^2"),
            context(states),
        )
        assertTrue(result.payload.optBoolean("ok"))
        assertTrue(result.payload.optString("result").contains("2"))
        assertTrue(result.payload.optString("latex").contains("x"))
    }

    @Test fun approvalRequestShowsPythonCodeSeparatelyFromArguments() {
        val spec = MathStudioCatalog.find("math_python_run_cell")!!
        val code = "import numpy as np\nprint(np.arange(3))"
        val req = VlmPolicyBroker.buildRequest(
            spec,
            JSONObject().put("code", code).put("place_image", true),
        )
        assertEquals("python", req.codeLanguage)
        assertEquals(code, req.code)
        assertTrue(req.arguments.contains("place_image"))
        assertFalse(req.arguments.contains("numpy"))
    }

    @Test fun deniedPolicyDoesNotRun() {
        val prefs = Preferences(vlmToolPolicies = mapOf("math_calculator_evaluate" to "deny"))
        val spec = MathStudioCatalog.find("math_calculator_evaluate")!!
        assertFalse(VlmPolicyBroker.authorize(prefs, spec, JSONObject().put("expression", "1+1")))
    }
}
