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
import org.junit.Assert.assertNotNull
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
            "Symbolic", "Units", "Data lab", "Matrix", "Python", "Catalog", "HTML", "Mermaid",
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

    private class FakeLeanBridge : LeanToolBridge {
        val projects = ArrayList<com.xnotes.core.model.LeanProject>()
        var opened: String? = null
        var insertedMarkdown = 0
        var insertedSnapshot = 0
        var updatedBlocks = 0
        var closed = false
        var lastColor: com.xnotes.core.model.Rgba? = null
        var lastOpenStudio: Boolean? = null
        override fun projects(): List<com.xnotes.core.model.LeanProject> = projects
        override fun activeProject(): com.xnotes.core.model.LeanProject? = projects.lastOrNull()
        override fun openProject(projectId: String?): com.xnotes.core.model.LeanProject? {
            val p = com.xnotes.ui.LeanToolSelection.project(projects, projectId)
            if (p != null) opened = p.id
            return p
        }
        override fun createProject(
            name: String?,
            source: String?,
            fileName: String?,
            toolchain: String?,
            serverUrl: String?,
            color: com.xnotes.core.model.Rgba,
            openStudio: Boolean,
        ): com.xnotes.core.model.LeanProject? {
            val display = com.xnotes.ui.LeanProofTool.title(name, source)
            val entry = com.xnotes.ui.LeanProofTool.fileName(fileName, display, source)
            val p = com.xnotes.core.model.LeanProject(
                name = display,
                files = mutableListOf(com.xnotes.core.model.LeanFile(entry, source ?: com.xnotes.core.model.LeanTemplates.EXAMPLE)),
                toolchain = toolchain ?: com.xnotes.core.model.LeanProject.DEFAULT_TOOLCHAIN,
                serverUrl = serverUrl.orEmpty(),
            )
            lastColor = color
            lastOpenStudio = openStudio
            projects.add(p)
            if (openStudio) opened = p.id
            return p
        }
        override fun setSource(projectId: String?, fileName: String?, source: String, append: Boolean): com.xnotes.core.model.LeanProject? {
            val p = com.xnotes.ui.LeanToolSelection.project(projects, projectId) ?: return null
            val f = com.xnotes.ui.LeanToolSelection.file(p, fileName)
            f.source = if (append) f.source + source else source
            return p
        }
        override fun addFile(projectId: String?, name: String?, source: String?): com.xnotes.core.model.LeanProject? {
            val p = com.xnotes.ui.LeanToolSelection.project(projects, projectId) ?: return null
            p.files.add(com.xnotes.core.model.LeanFile(com.xnotes.ui.LeanToolSelection.cleanFileName(name), source.orEmpty()))
            return p
        }
        override fun setServer(projectId: String?, serverUrl: String): com.xnotes.core.model.LeanProject? {
            val p = com.xnotes.ui.LeanToolSelection.project(projects, projectId) ?: return null
            val url = serverUrl.trim()
            if (url.isNotEmpty() && runCatching { com.xnotes.platform.LeanLspClient.parseEndpoint(url) }.isFailure) return null
            p.serverUrl = url
            return p
        }
        override fun check(projectId: String?, fileName: String?): String {
            val p = com.xnotes.ui.LeanToolSelection.project(projects, projectId) ?: return "unchecked"
            val f = com.xnotes.ui.LeanToolSelection.file(p, fileName)
            val st = if (Regex("\\b(sorry|admit)\\b").containsMatchIn(f.source)) com.xnotes.core.model.LeanStatus.SORRY else com.xnotes.core.model.LeanStatus.UNCHECKED
            p.status = st.id
            return st.id
        }
        override fun placeMarkdown(projectId: String?, fileName: String?): Boolean { insertedMarkdown++; return true }
        override fun placeSnapshot(projectId: String?, fileName: String?, useGoal: Boolean): Boolean { insertedSnapshot++; return true }
        override fun updateBlocks(projectId: String?): Int { updatedBlocks++; return 1 }
        override fun closeStudio() { closed = true }
    }

    @Test fun htmlAnimationToolValidatesInsertsAndStripsFences() = runBlocking {
        val names = MathStudioCatalog.specsForPane("HTML").map { it.name }
        assertTrue(names.contains("math_html_insert_animation"))
        assertTrue(MathStudioToolRouting.isPure("math_html_insert_animation"))

        var capturedTitle = ""
        var capturedHtml = ""
        var capturedAfter: Int? = null
        var calls = 0
        val callbacks = MathStudioCallbacks(
            insertHtmlAnimation = { title, html, after ->
                calls++
                capturedTitle = title
                capturedHtml = html
                capturedAfter = after
                HtmlAnimationInsertResult(
                    ok = true,
                    pageNumber = 3,
                    title = title,
                    file = HtmlAnimationTool.fileName(title),
                    bytes = html.toByteArray(Charsets.UTF_8).size,
                )
            },
        )
        val ctx = context(MathStudioStates(), callbacks)
        val html = "```html\n<!doctype html><html><body><canvas id='c'></canvas><script>requestAnimationFrame(function f(){})</script></body></html>\n```"
        val result = MathStudioApi.execute(
            "math_html_insert_animation",
            JSONObject().put("title", "  Pendulum   wave  ").put("html", html).put("after_page", 2),
            ctx,
        )
        assertTrue(result.payload.optBoolean("ok"))
        assertTrue(result.payload.optBoolean("inserted"))
        assertEquals("html_animation", result.payload.optString("kind"))
        assertEquals(3, result.payload.optInt("page"))
        assertEquals("Pendulum wave", capturedTitle)
        assertEquals(2, capturedAfter)
        assertEquals(1, calls)
        assertTrue(capturedHtml.startsWith("<!doctype html>"))
        assertFalse(capturedHtml.contains("```"))
        assertFalse(result.payload.optBoolean("allow_network"))

        val missing = MathStudioApi.execute("math_html_insert_animation", JSONObject(), ctx)
        assertFalse(missing.payload.optBoolean("ok"))
        val blank = MathStudioApi.execute("math_html_insert_animation", JSONObject().put("html", "   "), ctx)
        assertFalse(blank.payload.optBoolean("ok"))
        val noMarkup = MathStudioApi.execute("math_html_insert_animation", JSONObject().put("html", "alert(1)"), ctx)
        assertFalse(noMarkup.payload.optBoolean("ok"))
        val tooBig = MathStudioApi.execute(
            "math_html_insert_animation",
            JSONObject().put("html", "<html>" + "x".repeat(HtmlAnimationTool.MAX_BYTES) + "</html>"),
            ctx,
        )
        assertFalse(tooBig.payload.optBoolean("ok"))
        assertEquals(1, calls)

        val defaultTitle = MathStudioApi.execute(
            "math_html_insert_animation",
            JSONObject().put("html", "<html><body>ok</body></html>"),
            ctx,
        )
        assertTrue(defaultTitle.payload.optBoolean("ok"))
        assertEquals("HTML Animation", capturedTitle)
        assertNull(capturedAfter)

        val failedCtx = context(
            MathStudioStates(),
            MathStudioCallbacks(
                insertHtmlAnimation = { _, _, _ ->
                    HtmlAnimationInsertResult(false, error = "Interactive HTML animation pages require a paged note")
                },
            ),
        )
        val failed = MathStudioApi.execute(
            "math_html_insert_animation",
            JSONObject().put("html", "<html><body>ok</body></html>"),
            failedCtx,
        )
        assertFalse(failed.payload.optBoolean("ok"))
        assertTrue(failed.payload.optString("error").contains("paged note"))
    }

    @Test fun htmlAnimationHelperSanitizesNamesAndSources() {
        assertEquals("HTML Animation", HtmlAnimationTool.cleanTitle(null))
        assertEquals("My graph", HtmlAnimationTool.cleanTitle("  My \n graph  "))
        assertEquals("Pendulum_wave.html", HtmlAnimationTool.fileName("Pendulum wave"))
        assertEquals("Pendulum_wave.html", HtmlAnimationTool.fileName("Pendulum wave.html"))
        assertEquals("abc.html", HtmlAnimationTool.fileName("a/b:c?"))
        assertEquals("animation.html", HtmlAnimationTool.fileName("///"))
        assertEquals("<div>x</div>", HtmlAnimationTool.normalizeSource("```html\n<div>x</div>\n```"))
        assertEquals("<div>x</div>", HtmlAnimationTool.normalizeSource("  <div>x</div>  "))
        assertNull(HtmlAnimationTool.validate("<div>x</div>"))
        assertTrue(HtmlAnimationTool.validate("plain text") != null)
    }

    @Test fun mermaidDiagramToolValidatesNormalizesAndCallsCallback() = runBlocking {
        val names = MathStudioCatalog.specsForPane("Mermaid").map { it.name }
        assertTrue(names.contains("math_mermaid_create_diagram"))
        assertTrue(MathStudioToolRouting.isPure("math_mermaid_create_diagram"))
        assertFalse(MathStudioToolRouting.autoCreatesInstance("math_mermaid_create_diagram"))

        var capturedSource = ""
        var capturedTheme = ""
        var capturedReplace = false
        var calls = 0
        var replaced = false
        val callbacks = MathStudioCallbacks(
            createMermaidDiagram = { source, theme, replace ->
                calls++
                capturedSource = source
                capturedTheme = theme
                capturedReplace = replace
                MermaidDiagramInsertResult(
                    ok = true,
                    width = 640,
                    height = 480,
                    theme = theme,
                    replaced = replaced,
                )
            },
        )
        val ctx = context(MathStudioStates(), callbacks)
        val fenced = "```mermaid\nflowchart TD\n  A[Start] --> B{Ready?}\n```"
        val created = MathStudioApi.execute(
            "math_mermaid_create_diagram",
            JSONObject().put("source", fenced).put("theme", "forest"),
            ctx,
        )
        assertTrue(created.payload.optBoolean("ok"))
        assertTrue(created.payload.optBoolean("inserted"))
        assertFalse(created.payload.optBoolean("updated"))
        assertTrue(created.payload.optBoolean("editable"))
        assertEquals("mermaid_diagram", created.payload.optString("kind"))
        assertEquals(640, created.payload.optInt("width"))
        assertEquals(480, created.payload.optInt("height"))
        assertEquals("forest", created.payload.optString("theme"))
        assertEquals("flowchart TD\n  A[Start] --> B{Ready?}", capturedSource)
        assertEquals("forest", capturedTheme)
        assertFalse(capturedReplace)
        assertEquals(1, calls)

        replaced = true
        val updated = MathStudioApi.execute(
            "math_mermaid_create_diagram",
            JSONObject().put("source", "sequenceDiagram\n  Alice->>Bob: Hi").put("theme", "bogus").put("replace_selected", true),
            ctx,
        )
        assertTrue(updated.payload.optBoolean("ok"))
        assertTrue(updated.payload.optBoolean("updated"))
        assertFalse(updated.payload.optBoolean("inserted"))
        assertEquals("default", updated.payload.optString("theme"))
        assertEquals("default", capturedTheme)
        assertTrue(capturedReplace)
        assertEquals(2, calls)

        val missing = MathStudioApi.execute("math_mermaid_create_diagram", JSONObject(), ctx)
        assertFalse(missing.payload.optBoolean("ok"))
        val blank = MathStudioApi.execute("math_mermaid_create_diagram", JSONObject().put("source", "   "), ctx)
        assertFalse(blank.payload.optBoolean("ok"))
        val tooLong = MathStudioApi.execute(
            "math_mermaid_create_diagram",
            JSONObject().put("source", "flowchart LR\n" + "A --> B\n".repeat(MermaidTool.MAX_SOURCE_CHARS)),
            ctx,
        )
        assertFalse(tooLong.payload.optBoolean("ok"))
        assertEquals(2, calls)

        val failedCtx = context(
            MathStudioStates(),
            MathStudioCallbacks(
                createMermaidDiagram = { _, _, _ ->
                    MermaidDiagramInsertResult(false, error = "Parse error on line 2")
                },
            ),
        )
        val failed = MathStudioApi.execute(
            "math_mermaid_create_diagram",
            JSONObject().put("source", "invalid diagram"),
            failedCtx,
        )
        assertFalse(failed.payload.optBoolean("ok"))
        assertTrue(failed.payload.optString("error").contains("Parse error"))
    }

    @Test fun mermaidToolHelperStripsFencesAndNormalizesThemes() {
        assertEquals("flowchart TD\n A --> B", MermaidTool.normalizeSource("```mermaid\nflowchart TD\n A --> B\n```"))
        assertEquals("graph LR\n A --> B", MermaidTool.normalizeSource("  graph LR\n A --> B  "))
        assertEquals("default", MermaidTool.normalizeTheme(null))
        assertEquals("dark", MermaidTool.normalizeTheme(" DARK "))
        assertEquals("default", MermaidTool.normalizeTheme("unknown"))
        assertNull(MermaidTool.validate("flowchart TD\n A --> B"))
        assertTrue(MermaidTool.validate(" ") != null)
        assertTrue(MermaidTool.validate("x".repeat(MermaidTool.MAX_SOURCE_CHARS + 1)) != null)
    }

    @Test fun leanPaneToolsAreCataloguedAndOperateThroughBridge() = runBlocking {
        val names = MathStudioCatalog.specsForPane("Lean 4").map { it.name }
        assertTrue(names.containsAll(listOf(
            "math_lean_list_projects", "math_lean_create_project", "math_lean_create_proof",
            "math_lean_get_source", "math_lean_set_source", "math_lean_check",
            "math_lean_insert_markdown", "math_lean_insert_snapshot",
            "math_lean_set_server", "math_lean_close_studio",
        )))
        assertNotNull(MathStudioCatalog.find("math_lean_create_proof"))
        assertTrue(MathStudioToolRouting.isPure("math_lean_set_source"))
        val bridge = FakeLeanBridge()
        val ctx = context(MathStudioStates(), MathStudioCallbacks(lean = bridge))
        val created = MathStudioApi.execute(
            "math_lean_create_project",
            JSONObject().put("name", "GroupProof").put("source", "theorem foo : True := by sorry\n"),
            ctx,
        )
        assertTrue(created.payload.optBoolean("ok"))
        val pid = created.payload.getJSONObject("project").getString("project_id")
        assertTrue(pid.isNotBlank())
        assertEquals(1, bridge.projects.size)

        val read = MathStudioApi.execute("math_lean_get_source", JSONObject().put("project_id", pid), ctx)
        assertTrue(read.payload.optBoolean("ok"))
        assertTrue(read.payload.getString("source").contains("theorem foo"))

        val set = MathStudioApi.execute(
            "math_lean_set_source",
            JSONObject().put("project_id", pid).put("source", "theorem foo : True := by trivial\n"),
            ctx,
        )
        assertTrue(set.payload.optBoolean("ok"))
        assertEquals("unchecked", set.payload.optString("status"))

        val check = MathStudioApi.execute("math_lean_check", JSONObject().put("project_id", pid), ctx)
        assertTrue(check.payload.optBoolean("ok"))
        assertEquals("unchecked", check.payload.optString("status"))
        assertTrue(check.payload.optString("note").contains("No Lean LSP"))

        val add = MathStudioApi.execute(
            "math_lean_add_file",
            JSONObject().put("project_id", pid).put("name", "Lemma.lean").put("source", "lemma l : True := trivial\n"),
            ctx,
        )
        assertTrue(add.payload.optBoolean("ok"))

        val badUrl = MathStudioApi.execute(
            "math_lean_set_server",
            JSONObject().put("project_id", pid).put("server_url", "ws://evil.example.test/lsp"),
            ctx,
        )
        assertFalse(badUrl.payload.optBoolean("ok"))
        val goodUrl = MathStudioApi.execute(
            "math_lean_set_server",
            JSONObject().put("project_id", pid).put("server_url", "wss://lean.example.test/lsp"),
            ctx,
        )
        assertTrue(goodUrl.payload.optBoolean("ok"))
        assertEquals("wss://lean.example.test/lsp", bridge.projects.single().serverUrl)

        assertTrue(MathStudioApi.execute("math_lean_insert_markdown", JSONObject().put("project_id", pid), ctx).payload.optBoolean("ok"))
        assertTrue(MathStudioApi.execute("math_lean_insert_snapshot", JSONObject().put("project_id", pid).put("goal", true), ctx).payload.optBoolean("ok"))
        assertEquals(1, bridge.insertedMarkdown)
        assertEquals(1, bridge.insertedSnapshot)
        assertEquals(1, MathStudioApi.execute("math_lean_update_canvas", JSONObject().put("project_id", pid), ctx).payload.optInt("updated"))
        assertTrue(MathStudioApi.execute("math_lean_close_studio", JSONObject(), ctx).payload.optBoolean("ok"))
        assertTrue(bridge.closed)
        val missingBridge = MathStudioApi.execute("math_lean_list_projects", JSONObject(), context())
        assertFalse(missingBridge.payload.optBoolean("ok"))
    }

    @Test fun leanProofToolCreatesProjectFileIconColorAndHonorsOptions() = runBlocking {
        val bridge = FakeLeanBridge()
        val ctx = context(MathStudioStates(), MathStudioCallbacks(lean = bridge))
        val created = MathStudioApi.execute(
            "math_lean_create_proof",
            JSONObject()
                .put("title", "Sum of squares")
                .put("source", "theorem sum_sq (n : Nat) : True := by trivial\n")
                .put("file", "SumSquares.lean")
                .put("color", "purple")
                .put("open_studio", false),
            ctx,
        )
        assertTrue(created.payload.optBoolean("ok"))
        assertTrue(created.payload.optBoolean("created"))
        val pid = created.payload.getString("project_id")
        val project = created.payload.getJSONObject("project")
        assertEquals(pid, project.getString("project_id"))
        assertEquals("Sum of squares", created.payload.getString("title"))
        assertEquals("SumSquares.lean", created.payload.getString("file"))
        assertEquals("#9a42f5", created.payload.getString("color"))
        assertEquals("unchecked", created.payload.getString("status"))
        assertEquals("built-in", created.payload.getString("backend"))
        assertFalse(created.payload.getBoolean("studio_opened"))
        val icon = created.payload.getJSONObject("icon")
        assertEquals("Sum of squares", icon.getString("title"))
        assertEquals("#9a42f5", icon.getString("color"))
        assertTrue(icon.getBoolean("placed"))
        assertTrue(bridge.projects.single().files.single().source.contains("sum_sq"))
        assertEquals(com.xnotes.core.model.LeanAnchorItem.PALETTE[2], bridge.lastColor)
        assertEquals(false, bridge.lastOpenStudio)
        assertNull(bridge.opened)

        val second = MathStudioApi.execute(
            "math_lean_create_proof",
            JSONObject()
                .put("title", "Another proof")
                .put("source", "theorem another : True := by trivial\n"),
            ctx,
        )
        assertTrue(second.payload.optBoolean("ok"))
        assertEquals("another.lean", second.payload.getString("file"))
        assertEquals("#34a853", second.payload.getString("color"))
        assertEquals(true, second.payload.getBoolean("studio_opened"))
        assertEquals(bridge.projects.last().id, bridge.opened)

        val missingSource = MathStudioApi.execute(
            "math_lean_create_proof",
            JSONObject().put("title", "No source"),
            ctx,
        )
        assertFalse(missingSource.payload.optBoolean("ok"))
        val missingTitle = MathStudioApi.execute(
            "math_lean_create_proof",
            JSONObject().put("source", "theorem x : True := by trivial"),
            ctx,
        )
        assertFalse(missingTitle.payload.optBoolean("ok"))
        val tooBig = MathStudioApi.execute(
            "math_lean_create_proof",
            JSONObject().put("title", "Too big").put("source", "x".repeat(LeanProofTool.MAX_SOURCE_CHARS + 1)),
            ctx,
        )
        assertFalse(tooBig.payload.optBoolean("ok"))
        assertEquals(2, bridge.projects.size)
    }

    @Test fun leanProofToolHelpersNormalizeTitleFileAndColor() {
        assertEquals("Sum of squares", LeanProofTool.title("  Sum   of squares  ", "theorem sum_sq : True := trivial"))
        assertEquals("sum_sq", LeanProofTool.title("", "theorem sum_sq : True := trivial"))
        assertEquals("Proof", LeanProofTool.title("Proof.lean", ""))
        assertEquals("Untitled Proof", LeanProofTool.title("  ", ""))
        assertEquals("Theorem_1.lean", LeanProofTool.fileName(null, "Nice title", "theorem Theorem_1 : True := trivial"))
        assertEquals("Round_Trip.lean", LeanProofTool.fileName("Round Trip", "Nice title", null))
        assertEquals("Main.lean", LeanProofTool.fileName("   ", "   ", null))
        assertEquals("theorem t : True := by trivial\n", LeanProofTool.normalizeSource("```lean\ntheorem t : True := by trivial\n```"))
        assertEquals("open Nat\n", LeanProofTool.normalizeSource("open Nat\n"))
        val palette = com.xnotes.core.model.LeanAnchorItem.PALETTE
        assertEquals(palette[0], LeanProofTool.color(null, 0))
        assertEquals(palette[1], LeanProofTool.color(null, 1))
        assertEquals(palette[3], LeanProofTool.color("teal", 0))
        assertEquals(palette[5], LeanProofTool.color("yellow", 0))
        assertEquals(palette[6], LeanProofTool.color(6, 0))
        assertEquals(palette[2], LeanProofTool.color("#9a42f5", 0))
        assertEquals(palette[4], LeanProofTool.color("not-a-colour", 4))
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
