package com.xnotes.core.model

import com.xnotes.platform.MathlibPack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LeanImportsTest {
    @Test fun scansPublicMetaAndPlainImportsIgnoringCommentsAndStrings() {
        val source = """
            /- import Mathlib -- commented out -/
            module
            public import Mathlib.Tactic.Ring
            public meta import Mathlib.Data.Real.Basic
            -- import Mathlib
            def s := "import Mathlib"
            private import Batteries
        """.trimIndent()
        val scan = LeanImports.scan(source)
        assertEquals(listOf("Mathlib.Tactic.Ring", "Mathlib.Data.Real.Basic", "Batteries"), scan.imports)
        assertTrue(scan.usesMathlib)
        assertFalse(scan.exactMathlib)
        assertFalse(scan.hasBroadHub)
    }

    @Test fun flagsWholeMathlibAndBroadHubs() {
        val scan = LeanImports.scan("import Mathlib\nimport Mathlib.Analysis.All\n")
        assertTrue(scan.exactMathlib)
        assertTrue(scan.hasBroadHub)
        assertEquals(listOf("Mathlib", "Mathlib.Analysis.All"), scan.broadImports)
    }

    @Test fun deviceTierThresholdsUseLowRamAndTotalMemory() {
        assertEquals(DeviceTier.COMPACT, DeviceTierPolicy.tier(3_000_000_000L, false))
        assertEquals(DeviceTier.COMPACT, DeviceTierPolicy.tier(8_000_000_000L, true))
        assertEquals(DeviceTier.STANDARD, DeviceTierPolicy.tier(6_000_000_000L, false))
        assertEquals(DeviceTier.HIGH, DeviceTierPolicy.tier(12_000_000_000L, false))
        assertTrue(
            DeviceTierPolicy.heavyImportThresholdBytes(DeviceTier.COMPACT) <
                DeviceTierPolicy.heavyImportThresholdBytes(DeviceTier.STANDARD),
        )
    }

    @Test fun closureResolvesTransitivePackModulesOnly() {
        val json = """
            {
              "pack_id":"p","lean_version":"4.37.1","lean_githash":"g","mathlib_tag":"v",
              "mathlib_commit":"c","base_url":"https://example.invalid/p/",
              "total_compressed_bytes":10,"total_extracted_bytes":100,
              "chunks":[{"name":"a.pack","bytes":10,"sha256":"ab"}],
              "modules":{
                "Mathlib.A": {"deps":["Mathlib.B","Init"],"bytes":40,"chunk":0,"offset":0,"length":5,"root":".lake/build/lib/lean","files":["Mathlib/A.olean"]},
                "Mathlib.B": {"deps":["Mathlib.C"],"bytes":30,"chunk":0,"offset":5,"length":5,"root":".lake/build/lib/lean","files":["Mathlib/B.olean"]},
                "Mathlib.C": {"deps":[],"bytes":20,"chunk":0,"offset":10,"length":5,"root":".lake/build/lib/lean","files":["Mathlib/C.olean"]},
                "Mathlib.Other": {"deps":[],"bytes":5,"chunk":0,"offset":15,"length":5,"root":".lake/build/lib/lean","files":["Mathlib/Other.olean"]}
              }
            }
        """.trimIndent()
        val manifest = MathlibPack.parseManifest(json)
        val closure = MathlibPack.closure(manifest, listOf("Init", "Mathlib.A"))
        assertEquals(setOf("Mathlib.A", "Mathlib.B", "Mathlib.C"), closure.modules)
        assertEquals(90L, closure.bytes)
        assertEquals(listOf("Mathlib.A"), closure.roots)
    }

    @Test fun parsesOptionalSourcesAssetAndRejectsUnsafeNames() {
        val ok = MathlibPack.parseMeta(
            """{"pack_id":"p","chunks":[],"sources":{"name":"p-sources.zip","bytes":12,"sha256":"AB"}}""",
        )
        assertEquals("p-sources.zip", ok.sources?.name)
        assertEquals(12L, ok.sources?.bytes)
        assertEquals("ab", ok.sources?.sha256)
        val bad = MathlibPack.parseMeta(
            """{"pack_id":"p","chunks":[],"sources":{"name":"../evil.zip","bytes":12,"sha256":"ab"}}""",
        )
        assertEquals(null, bad.sources)
    }

    @Test fun rejectsUnsafeManifestPaths() {
        val json = """
            {"pack_id":"p","chunks":[],"modules":{
              "X": {"deps":[],"bytes":1,"chunk":0,"offset":0,"length":1,"root":"../outside","files":["../evil.olean"]}
            }}
        """.trimIndent()
        val manifest = MathlibPack.parseManifest(json)
        assertTrue(manifest.modules.isEmpty())
    }
}
