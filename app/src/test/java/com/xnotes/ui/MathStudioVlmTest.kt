package com.xnotes.ui

import com.xnotes.core.geometry.Rect
import com.xnotes.math.MatrixEvalValue
import com.xnotes.math.MatrixObject
import com.xnotes.math.MatrixScalar
import com.xnotes.settings.Preferences
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicReference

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

    @Test fun approvalPromptsQueueAndOnlyExplicitCurrentAnswerReleasesThem() {
        val spec = MathStudioCatalog.find("math_calculator_evaluate")!!
        val args = JSONObject().put("expression", "1+1")
        val firstResult = AtomicReference<Boolean?>()
        val secondResult = AtomicReference<Boolean?>()
        val firstThread = Thread { firstResult.set(VlmPolicyBroker.request(spec, args)) }
        val secondThread = Thread { secondResult.set(VlmPolicyBroker.request(spec, args)) }
        try {
            firstThread.start()
            val deadline = System.currentTimeMillis() + 5_000
            while (VlmPolicyBroker.pending.value == null && System.currentTimeMillis() < deadline) Thread.sleep(5)
            val firstRequest = VlmPolicyBroker.pending.value
            assertTrue(firstRequest != null)
            secondThread.start()
            // Answering the first prompt advances the queue; stale answers cannot release the second.
            VlmPolicyBroker.answer(firstRequest!!, true)
            var secondRequest: VlmApprovalRequest? = null
            while (System.currentTimeMillis() < deadline) {
                val p = VlmPolicyBroker.pending.value
                if (p != null && p !== firstRequest) { secondRequest = p; break }
                Thread.sleep(5)
            }
            assertTrue(secondRequest != null)
            firstThread.join(2_000)
            assertTrue(firstResult.get() == true)
            assertNull(secondResult.get())
            VlmPolicyBroker.answer(firstRequest, false)
            Thread.sleep(40)
            assertTrue(VlmPolicyBroker.pending.value === secondRequest)
            assertNull(secondResult.get())
            VlmPolicyBroker.answer(secondRequest!!, true)
            secondThread.join(2_000)
            assertTrue(secondResult.get() == true)
            assertNull(VlmPolicyBroker.pending.value)
        } finally {
            VlmPolicyBroker.cancelPending()
            firstThread.join(1_000)
            secondThread.join(1_000)
        }
    }

    @Test fun deniedPolicyDoesNotRun() {
        val prefs = Preferences(vlmToolPolicies = mapOf("math_calculator_evaluate" to "deny"))
        val spec = MathStudioCatalog.find("math_calculator_evaluate")!!
        assertFalse(VlmPolicyBroker.authorize(prefs, spec, JSONObject().put("expression", "1+1")))
    }

    @Test fun instanceToolsAreCataloguedAndActionToolsAcceptInstanceTargets() {
        val create = MathStudioCatalog.find("math_studio_create_instance")!!
        assertEquals("Math Studio", create.pane)
        assertTrue(create.parameters.getJSONArray("required").let { req ->
            (0 until req.length()).any { req.getString(it) == "name" }
        })
        assertTrue(MathStudioCatalog.find("math_studio_list_instances") != null)
        val evalProps = MathStudioCatalog.find("math_calculator_evaluate")!!.parameters.getJSONObject("properties")
        assertTrue(evalProps.has("instance_id"))
        assertTrue(evalProps.has("instance_name"))
        assertFalse(create.parameters.getJSONObject("properties").has("instance_id"))
    }

    @Test fun createInstancePlacesNamedButtonThroughCallbackAndReportsId() = runBlocking {
        val states = MathStudioStates()
        var gotName: String? = null
        var gotColor: Int? = null
        var selectedTab: String? = null
        val ctx = context(states, MathStudioCallbacks(
            createInstance = { name, color ->
                gotName = name
                gotColor = color
                "workspace-42"
            },
            selectTab = { selectedTab = it },
        ))
        val result = MathStudioApi.execute(
            "math_studio_create_instance",
            JSONObject()
                .put("name", "  Projectile   Motion ")
                .put("color", "green")
                .put("tab", "graph_2d"),
            ctx,
        )
        assertTrue(result.payload.optBoolean("ok"))
        assertEquals("Projectile Motion", gotName)
        assertEquals(1, gotColor)
        assertEquals("GRAPH_2D", selectedTab)
        assertEquals("workspace-42", result.payload.optString("instance_id"))
        assertEquals("Projectile Motion", result.payload.optString("instance_name"))
        assertTrue(result.changed)

        val missing = MathStudioApi.execute(
            "math_studio_create_instance",
            JSONObject(),
            ctx,
        )
        assertFalse(missing.payload.optBoolean("ok"))
    }

    @Test fun listInstancesReturnsPlacedRefsWithoutChangingWorkspace() = runBlocking {
        val ctx = context(MathStudioStates(), MathStudioCallbacks(
            listInstances = {
                listOf(
                    MathStudioInstanceRef("id-1", "Sine Wave", "GRAPH_2D"),
                    MathStudioInstanceRef("id-2", "Matrix Work", "MATRIX"),
                )
            },
        ))
        val result = MathStudioApi.execute("math_studio_list_instances", JSONObject(), ctx)
        assertTrue(result.payload.optBoolean("ok"))
        assertFalse(result.changed)
        assertEquals(2, result.payload.optInt("count"))
        val list = result.payload.getJSONArray("instances")
        assertEquals("id-1", list.getJSONObject(0).getString("instance_id"))
        assertEquals("Sine Wave", list.getJSONObject(0).getString("name"))
        assertEquals("GRAPH_2D", list.getJSONObject(0).getString("tab"))
    }

    @Test fun automaticInstanceNamesAreDescriptiveAndNormalized() {
        val calc = JSONObject().put("expression", "2 + 3 * 4")
        assertEquals(
            "Calculation: 2 + 3 * 4",
            MathStudioInstanceNaming.defaultName("math_calculator_evaluate", calc, "Evaluate expression"),
        )
        val graph = JSONObject().put("expressions", JSONArray().put("sin(x)"))
        assertEquals(
            "2D Graph: sin(x)",
            MathStudioInstanceNaming.defaultName("math_graph2d_insert", graph, "Insert 2D graph"),
        )
        val plot = JSONObject().put("code", "import matplotlib.pyplot as plt\nplt.plot([1,2])")
        assertEquals("Python Plot", MathStudioInstanceNaming.defaultName("math_python_run_cell", plot, "Run Python cell"))
        assertEquals(
            "Named by model",
            MathStudioInstanceNaming.defaultName(
                "math_matrix_evaluate",
                JSONObject().put("expression", "det(A)").put("instance_name", "  Named by   model "),
                "Evaluate matrix expression",
            ),
        )
        val long = "x".repeat(200)
        assertTrue((MathStudioInstanceNaming.clean(long) ?: "").length <= MathStudioInstanceNaming.MAX_NAME_CHARS)
        assertEquals(4, MathStudioInstanceNaming.colorIndex(JSONObject().put("color", "purple")))
        assertEquals(2, MathStudioInstanceNaming.colorIndex(JSONObject().put("color", 2)))
        for ((index, name) in com.xnotes.core.model.MathStudioInstanceItem.COLOR_NAMES.withIndex()) {
            assertEquals(index, MathStudioInstanceNaming.colorIndex(JSONObject().put("color", name.uppercase())))
            assertEquals(index, MathStudioInstanceNaming.colorIndex(JSONObject().put("color", index)))
            val hex = com.xnotes.core.model.Rgba.toHex(com.xnotes.core.model.MathStudioInstanceItem.PALETTE[index])
            assertEquals(index, MathStudioInstanceNaming.colorIndex(JSONObject().put("color", hex)))
        }
        assertEquals(null, MathStudioInstanceNaming.colorIndex(JSONObject().put("color", "chartreuse")))
    }

    @Test fun automaticInstancePlacementAvoidsStackingButtons() {
        val base = Rect(100.0, 100.0, 48.0, 48.0)
        val occupied = listOf(base.outset(6.0))
        val moved = MathStudioInstanceLayout.avoidOverlap(base, Rect(0.0, 0.0, 400.0, 600.0), occupied)
        assertFalse(moved.intersects(occupied[0]))
        assertTrue(moved.left >= 0.0 && moved.right <= 400.0 && moved.top >= 0.0 && moved.bottom <= 600.0)
        assertEquals(base, MathStudioInstanceLayout.avoidOverlap(base, null, emptyList()))
    }
}
