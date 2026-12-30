package com.xnotes.python

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.Base64

class PythonNotebookStateTest {
    private fun roundTrip(a: PythonNotebookState): PythonNotebookState {
        val b = PythonNotebookState()
        b.restore(a.toJsonString())
        return b
    }

    @Test fun cellsOutputsVariablesAndFilesRoundTrip() {
        val a = PythonNotebookState()
        a.allowBackground = true
        val cell = NotebookCell(
            id = "cell-a",
            code = "import sympy as sp\nx = sp.Symbol('x')\nx**2\n",
            outputs = listOf(
                PythonOutput("text", text = "hello", isResult = false),
                PythonOutput("latex", latex = "x^{2}", text = "x**2"),
                PythonOutput("table", columns = listOf("a", "b"), rows = listOf(listOf("1", "2")), totalRows = 3),
                PythonOutput("image", imageBase64 = "iVBORw0KGgo=", width = 320, height = 200),
            ),
            execCount = 2,
            stdout = "out\n",
            stderr = "warn\n",
            durationMs = 42,
        )
        a.cells.add(cell)
        a.addCell(code = "x + 1")
        a.variables = listOf(KernelVariable("x", "Symbol", "", "x", "sympy.core.symbol"))
        a.files.add(SandboxFile("data.csv", 3, "text/csv", "YSxiCg=="))
        a.files.add(SandboxFile("plot.png", 4, "image/png", Base64.getEncoder().encodeToString(byteArrayOf(1, 2, 3, 4))))

        val b = roundTrip(a)
        assertTrue(b.allowBackground)
        assertEquals(2, b.cells.size)
        assertEquals("cell-a", b.cells[0].id)
        assertEquals(2, b.cells[0].execCount)
        assertEquals(42, b.cells[0].durationMs)
        assertEquals("out\n", b.cells[0].stdout)
        assertEquals("warn\n", b.cells[0].stderr)
        assertEquals(4, b.cells[0].outputs.size)
        assertEquals("latex", b.cells[0].outputs[1].type)
        assertEquals("x^{2}", b.cells[0].outputs[1].latex)
        assertEquals(listOf(listOf("1", "2")), b.cells[0].outputs[2].rows)
        assertEquals(3, b.cells[0].outputs[2].totalRows)
        assertEquals(320, b.cells[0].outputs[3].width)
        assertEquals("x + 1", b.cells[1].code)
        assertEquals(1, b.variables.size)
        assertEquals("Symbol", b.variables[0].type)
        assertEquals(2, b.files.size)
        assertEquals("YSxiCg==", b.files[0].dataBase64)
        assertTrue(b.restoredFromBundle)
    }

    @Test fun markdownCellsMoveDuplicateAndClearOutputs() {
        val state = PythonNotebookState()
        state.ensureCell()
        val first = state.cells.first()
        first.setCode("x = 1")
        first.stdout = "1"
        first.outputs = listOf(PythonOutput("text", text = "1"))
        val md = state.addCell(kind = KIND_MARKDOWN)
        md.setCode("# Heading")
        val copy = state.duplicateCell(first.id)!!
        assertEquals("", copy.stdout)
        assertEquals("x = 1", copy.code)
        assertEquals(3, state.cells.size)
        assertTrue(state.moveCell(copy.id, 1))
        assertEquals(md.id, state.cells[1].id)
        assertEquals(copy.id, state.cells[2].id)
        assertTrue(state.moveCell(md.id, -1))
        assertEquals(md.id, state.cells[0].id)
        assertEquals(first.id, state.cells[1].id)
        state.clearAllOutputs()
        assertFalse(first.hasOutput)
        val restored = roundTrip(state)
        assertEquals(3, restored.cells.size)
        assertEquals(KIND_MARKDOWN, restored.cells[0].kind)
        assertEquals(KIND_CODE, restored.cells[1].kind)
        assertEquals("# Heading", restored.cells[0].code)
    }

    @Test fun sharedNotebookDoesNotLeakBetweenStates() {
        val a = PythonNotebookState().apply { cells.add(NotebookCell(id = "a", code = "secret = 1")) }
        val b = PythonNotebookState().apply { cells.add(NotebookCell(id = "b", code = "secret = 2")) }
        val copyA = roundTrip(a)
        val copyB = roundTrip(b)
        assertEquals("secret = 1", copyA.cells.single().code)
        assertEquals("secret = 2", copyB.cells.single().code)
        copyA.cells[0].setCode("changed")
        assertEquals("secret = 1", roundTrip(a).cells.single().code)
        assertEquals("secret = 2", roundTrip(b).cells.single().code)
    }

    @Test fun cellInsertAndResultApply() {
        val cell = NotebookCell(code = "x = 1")
        cell.editor = cell.editor.copy(selection = androidx.compose.ui.text.TextRange(0, 1))
        cell.insert("y = 2\n")
        assertEquals("y = 2\n = 1", cell.code)
        cell.running = true
        cell.queued = true
        cell.applyResult(
            KernelResult(
                ok = false,
                execCount = 3,
                error = "ZeroDivisionError: division by zero",
                traceback = "Traceback...",
                durationMs = 12,
            ),
        )
        assertFalse(cell.running)
        assertFalse(cell.queued)
        assertEquals(3, cell.execCount)
        assertEquals("ZeroDivisionError: division by zero", cell.error)
        assertEquals(12, cell.durationMs)
        cell.applyResult(KernelResult.cancelled("cell"))
        assertEquals("Cancelled", cell.error)
    }
}

class KernelProtocolTest {
    @Test fun parsesRichOutputsVariablesAndErrors() {
        val raw = JSONObject()
            .put("ok", true)
            .put("execCount", 4)
            .put("stdout", "hi\n")
            .put("stderr", "")
            .put("durationMs", 37)
            .put("outputs", org.json.JSONArray()
                .put(JSONObject().put("type", "latex").put("latex", "\\frac{1}{2}").put("text", "1/2"))
                .put(JSONObject().put("type", "table").put("columns", org.json.JSONArray(listOf("a", "b")))
                    .put("rows", org.json.JSONArray(listOf(org.json.JSONArray(listOf(1, 2.5)))))
                    .put("totalRows", 51))
                .put(JSONObject().put("type", "image").put("data", "aGVsbG8=").put("width", 800).put("height", 600)))
            .put("variables", org.json.JSONArray()
                .put(JSONObject().put("name", "df").put("type", "DataFrame").put("shape", "50×3").put("preview", "array")))
            .toString()
        val result = KernelResult.parse(raw)
        assertTrue(result.ok)
        assertEquals(4, result.execCount)
        assertEquals("hi\n", result.stdout)
        assertEquals(37, result.durationMs)
        assertEquals(3, result.outputs.size)
        assertEquals("\\frac{1}{2}", result.outputs[0].latex)
        assertEquals("2.5", result.outputs[1].rows[0][1])
        assertEquals(51, result.outputs[1].totalRows)
        assertEquals("aGVsbG8=", result.outputs[2].imageBase64)
        assertEquals(800, result.outputs[2].width)
        assertEquals("df", result.variables.single().name)
        assertEquals("50×3", result.variables.single().shape)
    }

    @Test fun parsesMarkdownAndKernelSuppliedArrayTables() {
        val raw = JSONObject()
            .put("ok", true)
            .put("outputs", org.json.JSONArray()
                .put(JSONObject().put("type", "markdown").put("text", "# Heading"))
                .put(JSONObject().put("type", "table").put("columns", org.json.JSONArray(listOf("index", "0", "1")))
                    .put("rows", org.json.JSONArray(listOf(
                        org.json.JSONArray(listOf("(0, 0)", 1, 2)),
                        org.json.JSONArray(listOf("(0, 1)", 3, 4)),
                    )))
                    .put("totalRows", 3)))
            .toString()
        val result = KernelResult.parse(raw)
        assertTrue(result.ok)
        assertEquals(2, result.outputs.size)
        assertEquals("markdown", result.outputs[0].type)
        assertEquals("# Heading", result.outputs[0].text)
        assertEquals("table", result.outputs[1].type)
        assertEquals(listOf("index", "0", "1"), result.outputs[1].columns)
        assertEquals("(0, 0)", result.outputs[1].rows[0][0])
        assertEquals("4", result.outputs[1].rows[1][2])
        assertEquals(3, result.outputs[1].totalRows)
    }

    @Test fun errorAndCancellationAreDetected() {
        val error = KernelResult.parse("{\"ok\":false,\"error\":\"NameError: x\",\"errorType\":\"NameError\",\"traceback\":\"tb\"}")
        assertFalse(error.ok)
        assertEquals("NameError: x", error.error)
        assertEquals("tb", error.traceback)
        val interrupted = KernelResult.parse("{\"ok\":false,\"error\":\"KeyboardInterrupt: \",\"errorType\":\"KeyboardInterrupt\"}")
        assertTrue(interrupted.cancelled)
        val requested = KernelResult.parse("{\"ok\":true}", cancelRequested = true)
        assertTrue(requested.cancelled)
        val broken = KernelResult.parse("not json")
        assertFalse(broken.ok)
        assertNotNull(broken.error)
    }
}

class SandboxStoreTest {
    private fun tempDir(): File = Files.createTempDirectory("sandbox-test").toFile()

    @Test fun importSanitisesNamesAndRoundTripsThroughBundle() {
        val root = tempDir()
        try {
            val imported = SandboxStore.importFile(root, "../../evil data.csv", "a,b\n1,2\n".toByteArray(), "text/csv")
            assertNotNull(imported)
            assertEquals("evil data.csv", imported!!.name)
            assertEquals("text/csv", imported.mime)
            assertNull("no parent escape", SandboxStore.resolveInside(root, "../evil data.csv"))
            val restoredRoot = tempDir()
            try {
                assertEquals(1, SandboxStore.restoreFiles(restoredRoot, listOf(imported)))
                assertEquals("a,b\n1,2\n", File(restoredRoot, "evil data.csv").readText())
            } finally {
                restoredRoot.deleteRecursively()
            }
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun safePathsRejectTraversalAndAbsolutePaths() {
        assertNull(SandboxStore.safeRelativePath("../secret"))
        assertNull(SandboxStore.safeRelativePath("a/../../secret"))
        assertNull(SandboxStore.safeRelativePath("/data/user/0/secret"))
        assertNull(SandboxStore.safeRelativePath("\\windows\\secret"))
        assertNull(SandboxStore.safeRelativePath("C:\\secret"))
        assertEquals("sub/out.csv", SandboxStore.safeRelativePath("sub/out.csv"))
        assertEquals("a.csv", SandboxStore.sanitizeImportName("folder/a.csv"))
        assertEquals("file.csv", SandboxStore.sanitizeImportName("..\\file.csv"))
    }

    @Test fun incrementalScanReusesUnchangedFilesAndDetectsEdits() {
        val root = tempDir()
        try {
            SandboxStore.writeRelative(root, "a.txt", "one".toByteArray())
            val first = SandboxStore.scanIncremental(root, emptyList(), emptyMap())
            assertTrue(first.changed)
            assertEquals(1, first.files.size)
            val stamps = first.stamps
            val second = SandboxStore.scanIncremental(root, first.files, stamps)
            assertFalse(second.changed)
            assertTrue(second.files.single() === first.files.single())
            val file = File(root, "a.txt")
            Thread.sleep(1100)
            file.writeBytes("two!".toByteArray())
            val third = SandboxStore.scanIncremental(root, second.files, second.stamps)
            assertTrue(third.changed)
            assertEquals("two!", String(java.util.Base64.getDecoder().decode(third.files.single().dataBase64)))
            val fourth = SandboxStore.scanIncremental(root, third.files, third.stamps)
            assertFalse(fourth.changed)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun manimIsBundledAndInstalledByDefault() {
        val bundled = PythonPackageManager.BUNDLED.firstOrNull { it.name == "manim" }
        assertNotNull("manim should be a bundled, always-installed package", bundled)
        assertEquals("manim", bundled!!.importName)
        assertEquals("xnotes-manim-compat-1", bundled.version)
        assertTrue(bundled.description.contains("Manim", ignoreCase = true))
        assertTrue(PythonPackageManager.TRUSTED.any { it.name == "manim" })
    }

    @Test fun manimPhysicsIsBundledAndInstalledByDefault() {
        val bundled = PythonPackageManager.BUNDLED.firstOrNull { it.name == "manim-physics" }
        assertNotNull("manim-physics should be a bundled, always-installed package", bundled)
        assertEquals("manim_physics", bundled!!.importName)
        assertEquals("xnotes-manim-physics-compat-1", bundled.version)
        assertTrue(bundled.description.contains("manim_physics", ignoreCase = true))
        assertTrue(PythonPackageManager.TRUSTED.any { it.name == "manim-physics" && it.importName == "manim_physics" })
    }

    @Test fun qiskitAndQiskitAerAreBundledAndInstalledByDefault() {
        val qiskit = PythonPackageManager.BUNDLED.firstOrNull { it.name == "qiskit" }
        assertNotNull("qiskit should be a bundled, always-installed package", qiskit)
        assertEquals("qiskit", qiskit!!.importName)
        assertEquals("1.3.0", qiskit.version)
        assertTrue(qiskit.description.contains("Qiskit", ignoreCase = true))
        assertTrue(PythonPackageManager.TRUSTED.any { it.name == "qiskit" && it.importName == "qiskit" })

        val aer = PythonPackageManager.BUNDLED.firstOrNull { it.name == "qiskit-aer" }
        assertNotNull("qiskit-aer should be a bundled, always-installed package", aer)
        assertEquals("qiskit_aer", aer!!.importName)
        assertEquals("0.15.0", aer.version)
        assertTrue(aer.description.contains("Aer", ignoreCase = true))
        assertTrue(PythonPackageManager.TRUSTED.any { it.name == "qiskit-aer" && it.importName == "qiskit_aer" })
        // Bundled Qiskit satisfies the installable pure-Python Qiskit ecosystem packages.
        assertTrue(PythonPackageManager.versionSatisfies(qiskit.version, ">=1.0"))
        assertTrue(PythonPackageManager.versionSatisfies(qiskit.version, "<=1.3"))
    }

    @Test fun trustedCatalogIncludesQuantumAndSciencePackages() {
        val names = PythonPackageManager.TRUSTED.map { it.name }.toSet()
        val required = listOf(
            "qiskit", "qiskit-aer", "qiskit-algorithms", "qiskit-dynamics", "qiskit-qasm3-import",
            "openqasm3", "arraylias", "multiset",
            "pint", "uncertainties", "control", "simpy", "mpmath", "pyomo", "plotly", "narwhals",
            "emcee", "corner", "dynesty", "ase", "periodictable", "chemparse", "skyfield", "sgp4",
            "jplephem", "imageio", "scikit-fuzzy", "pygad", "pyparsing", "beautifultable", "wcwidth",
            "dill", "stevedore", "tqdm", "attrs", "sortedcontainers", "tenacity", "decorator",
            "platformdirs", "flexcache", "flexparser", "pooch", "threadpoolctl", "interface-meta",
            "autograd", "opt-einsum", "setuptools",
        )
        val missing = required.filter { it !in names }
        assertTrue("Missing trusted science packages: $missing", missing.isEmpty())
        assertEquals("skfuzzy", PythonPackageManager.TRUSTED.first { it.name == "scikit-fuzzy" }.importName)
        assertEquals("qiskit_algorithms", PythonPackageManager.TRUSTED.first { it.name == "qiskit-algorithms" }.importName)
        assertEquals("qiskit_qasm3_import", PythonPackageManager.TRUSTED.first { it.name == "qiskit-qasm3-import" }.importName)
        assertEquals("opt_einsum", PythonPackageManager.TRUSTED.first { it.name == "opt-einsum" }.importName)
        assertEquals("interface_meta", PythonPackageManager.TRUSTED.first { it.name == "interface-meta" }.importName)
        assertTrue(PythonPackageManager.TRUSTED.all { it.description.isNotBlank() && it.importName.isNotBlank() })
    }

    @Test fun versionSpecifiersAndNormalization() {
        assertEquals("typing-extensions", PythonPackageManager.normalize("Typing_Extensions"))
        assertTrue(PythonPackageManager.versionSatisfies("2.32.3", ">=2.31,<3"))
        assertTrue(PythonPackageManager.versionSatisfies("3.4.1", ">=2.0"))
        assertFalse(PythonPackageManager.versionSatisfies("3.0.0", "<3"))
        assertTrue(PythonPackageManager.versionSatisfies("1.4.2", "~=1.4.0"))
        assertFalse(PythonPackageManager.versionSatisfies("1.5.0", "~=1.4.0"))
        assertTrue(PythonPackageManager.compareVersions("2.0.1", "2.0") > 0)
    }

    @Test fun scanCapturesNotebookWrittenFilesAndSkipsHiddenInternalDirs() {
        val root = tempDir()
        try {
            SandboxStore.writeRelative(root, "out/result.csv", "x,y\n1,2\n".toByteArray())
            File(root, ".mplconfig/font.cache").apply { parentFile?.mkdirs(); writeText("cache") }
            val files = SandboxStore.scan(root)
            assertEquals(listOf("out/result.csv"), files.map { it.name })
            assertEquals("text/csv", files.single().mime)
            assertEquals(Base64.getEncoder().encodeToString("x,y\n1,2\n".toByteArray()), files.single().dataBase64)
        } finally {
            root.deleteRecursively()
        }
    }
}

class PythonRuntimeTest {
    private class FakeBackend : KernelBackend {
        var startCount = 0
        var shutdownCount = 0
        var shouldFail = false
        var memoryKb = 1234L
        var lastCode = ""
        var cancelled = false
        override fun start(configDir: File, cacheDir: File, packagesDir: File) {
            startCount++
            if (shouldFail) throw IllegalStateException("boot failed")
        }
        override fun reloadPackages(packagesDir: File): String = "{\"ok\":true}"
        override fun execute(sessionId: String, code: String, sandboxPath: String): String {
            lastCode = code
            return "{\"ok\":true,\"execCount\":1,\"outputs\":[],\"variables\":[]}"
        }
        override fun cancel(sessionId: String): Boolean {
            cancelled = true
            return true
        }
        override fun reset(sessionId: String, sandboxPath: String): String = "{\"ok\":true}"
        override fun drop(sessionId: String): String = "{\"ok\":true}"
        override fun shutdown(): String {
            shutdownCount++
            return "{\"ok\":true}"
        }
        override fun memory(): String = "{\"sessions\":1,\"variables\":2,\"rssKb\":$memoryKb,\"objects\":9}"
    }

    @Test fun engineIsDormantUntilStartedAndReturnsToOff() {
        val backend = FakeBackend()
        val runtime = PythonRuntime(backend)
        assertEquals(PythonEngineState.OFF, runtime.info.value.state)
        assertEquals(0, backend.startCount)
        val dir = Files.createTempDirectory("py-runtime").toFile()
        try {
            assertTrue(runtime.startBlocking(dir, dir, dir))
            assertEquals(PythonEngineState.READY, runtime.info.value.state)
            assertEquals(1, backend.startCount)
            // Idempotent while booted: no duplicate VM.
            assertTrue(runtime.startBlocking(dir, dir, dir))
            assertEquals(1, backend.startCount)
            runtime.beginTask()
            assertEquals(PythonEngineState.RUNNING, runtime.info.value.state)
            val raw = runtime.executeBlocking("s1", "1+1", dir.absolutePath)
            assertTrue(raw.contains("\"ok\":true"))
            assertEquals("1+1", backend.lastCode)
            assertTrue(backend.cancel("s1"))
            runtime.endTask()
            assertEquals(PythonEngineState.READY, runtime.info.value.state)
            runtime.refreshMemoryBlocking()
            assertEquals(1234L, runtime.info.value.ramKb)
            assertEquals(9, runtime.info.value.objects)
            assertTrue(runtime.shutdownBlocking())
            assertEquals(1, backend.shutdownCount)
            assertEquals(PythonEngineState.OFF, runtime.info.value.state)
            assertEquals(0L, runtime.info.value.ramKb)
            // A later activation boots again cleanly.
            assertTrue(runtime.startBlocking(dir, dir, dir))
            assertEquals(2, backend.startCount)
            assertTrue(runtime.shutdownBlocking())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun bootFailureSurfacesErrorAndShutdownIsSafe() {
        val backend = FakeBackend().apply { shouldFail = true }
        val runtime = PythonRuntime(backend)
        val dir = Files.createTempDirectory("py-runtime-fail").toFile()
        try {
            assertFalse(runtime.startBlocking(dir, dir, dir))
            assertEquals(PythonEngineState.ERROR, runtime.info.value.state)
            assertEquals("boot failed", runtime.info.value.error)
            assertTrue(runtime.shutdownBlocking())
            assertEquals(PythonEngineState.OFF, runtime.info.value.state)
            val exec = runtime.executeBlocking("s", "x", dir.absolutePath)
            assertTrue(exec.contains("not running"))
        } finally {
            dir.deleteRecursively()
        }
    }
}
