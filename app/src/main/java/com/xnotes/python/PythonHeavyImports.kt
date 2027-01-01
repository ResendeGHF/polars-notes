package com.xnotes.python

/** Lightweight pre-flight scan for Python stacks that tend to allocate large native heaps. */
object PythonHeavyImports {
    private val IMPORT_RE = Regex("""(?m)^[ \t]*(?:import|from)[ \t]+([A-Za-z_][A-Za-z0-9_]*)""")
    private val HEAVY = setOf(
        "torch", "tensorflow", "jax", "scipy", "sympy", "matplotlib", "sklearn", "pandas", "cv2",
    )

    fun heavyModules(code: String): List<String> =
        IMPORT_RE.findAll(code).map { it.groupValues[1] }.filter { it in HEAVY }.distinct().toList()
}
