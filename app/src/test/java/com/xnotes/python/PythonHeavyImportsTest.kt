package com.xnotes.python

import org.junit.Assert.assertEquals
import org.junit.Test

class PythonHeavyImportsTest {
    @Test fun findsHeavyImportsIgnoringIndentedPlainImports() {
        val code = """
            import numpy as np
            from scipy import optimize
            import sympy as sp
            import matplotlib.pyplot as plt
            x = "import torch"
            import pandas as pd
        """.trimIndent()
        assertEquals(listOf("scipy", "sympy", "matplotlib", "pandas"), PythonHeavyImports.heavyModules(code))
    }

    @Test fun ordinaryScientificImportsDoNotTrigger() {
        assertEquals(emptyList<String>(), PythonHeavyImports.heavyModules("import numpy\nimport math\n"))
    }
}
