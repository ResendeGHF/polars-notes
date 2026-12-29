package com.xnotes.core.stroke

import com.xnotes.core.geometry.Pt
import com.xnotes.core.infinite.InkPass
import com.xnotes.core.infinite.ItemMesher
import com.xnotes.core.infinite.MeshData
import com.xnotes.core.infinite.StrokeTessellator
import com.xnotes.core.model.Rgba
import com.xnotes.core.model.Stroke
import com.xnotes.core.pal.BlendMode
import com.xnotes.core.pal.FillRule
import com.xnotes.core.pal.Renderer
import com.xnotes.core.pal.ribbonJoinStations
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pencil end to end: grainy pressure-toned graphite, live and committed alike. */
class PencilStrokeTest {

    private fun samples(count: Int, pressure: (Int) -> Double = { i -> 0.3 + 0.5 * (i % 5) / 4.0 }): List<Sample> {
        val out = ArrayList<Sample>(count)
        for (i in 0 until count) {
            val u = i * 0.35
            out.add(Sample(100.0 + u * 9.0, 200.0 + kotlin.math.sin(u) * 12.0, pressure(i)))
        }
        return out
    }

    private fun pencil(pressure: (Int) -> Double = { i -> 0.3 + 0.5 * (i % 5) / 4.0 }): Stroke {
        val s = Stroke(Tool.PENCIL, ToolDefaults.configFor(Tool.PENCIL).copy(rgba = Rgba(64, 64, 64)))
        s.finished = false
        for (sm in samples(120, pressure)) s.addSample(sm)
        s.finished = true
        s.trimToSize()
        return s
    }

    @Test fun pressureDarkensAndThickensGraphite() {
        val light = pencil { 0.25 }
        val hard = pencil { 0.9 }
        val gl = light.geometry()
        val gh = hard.geometry()
        assertEquals(gl.pointCount, gh.pointCount)
        var lightW = 0.0
        var hardW = 0.0
        for (i in 0 until gl.pointCount) {
            lightW += gl.hw(i)
            hardW += gh.hw(i)
        }
        assertTrue("harder pressure should thicken the stroke", hardW > lightW * 1.05)
        assertTrue(meanDensity(hard, gh) > meanDensity(light, gl))
    }

    @Test fun grainPhaseIsStablePerStrokeAndVariesAcrossStrokes() {
        val a = PencilStyle.of(100.0, 200.0)
        val b = PencilStyle.of(100.0, 200.0)
        assertEquals(a.phaseX, b.phaseX, 0.0)
        assertEquals(a.phaseY, b.phaseY, 0.0)
        val c = PencilStyle.of(500.0, 600.0)
        assertTrue(c.phaseX != a.phaseX || c.phaseY != a.phaseY)
        for (p in listOf(0.0, 1.0, 0.5, 0.123)) {
            val q = PencilStyle.of(p * 37.0, p * 91.0)
            assertTrue(q.phaseX in 0.0..1.0 && q.phaseY in 0.0..1.0)
        }
    }

    @Test fun toneMappingAnswersPressure() {
        assertEquals(0.48, PencilStyle.densityFor(0.0), 1e-9)
        assertEquals(0.88, PencilStyle.densityFor(1.0), 1e-9)
        assertEquals(0.48 + 0.40 * Math.pow(0.5, 0.72), PencilStyle.densityFor(0.5), 1e-9)
        assertEquals(0.42, PencilStyle.shadeFor(0.0), 1e-9)
        assertEquals(1.0, PencilStyle.shadeFor(1.0), 1e-9)
        assertEquals(0.42 + 0.58 * Math.pow(0.5, 0.72), PencilStyle.shadeFor(0.5), 1e-9)
        var prevD = -1.0
        var prevS = -1.0
        var p = 0.0
        while (p <= 1.0) {
            val d = PencilStyle.densityFor(p)
            val sh = PencilStyle.shadeFor(p)
            assertTrue(d in 0.0..PencilStyle.DENSITY_MAX)
            assertTrue(sh in 0.0..1.0)
            assertTrue(d >= prevD && sh >= prevS)
            prevD = d
            prevS = sh
            p += 0.05
        }
        for (b in 0 until PencilStyle.BANDS) {
            assertTrue(PencilStyle.bandDensity(b) in 0.0..PencilStyle.DENSITY_MAX)
            assertTrue(PencilStyle.bandShade(b) in 0.0..1.0)
        }
        var q = 0.0
        while (q <= 1.0) {
            val band = PencilStyle.bandOf(q)
            assertTrue(band in 0 until PencilStyle.BANDS)
            assertTrue(kotlin.math.abs(PencilStyle.bandDensity(band) - PencilStyle.densityFor(q)) <= 1.0 / PencilStyle.BANDS + 1e-9)
            assertTrue(kotlin.math.abs(PencilStyle.bandShade(band) - PencilStyle.shadeFor(q)) <= 1.0 / PencilStyle.BANDS + 1e-9)
            q += 0.05
        }
        assertTrue(PencilStyle.densityFor(-2.0).isFinite())
        assertTrue(PencilStyle.densityFor(99.0).isFinite())
        assertTrue(PencilStyle.densityFor(Double.NaN).isFinite())
        assertEquals(PencilStyle.bandOf(0.0), PencilStyle.bandOf(0.0))
    }

    @Test fun meshCarriesInkWithRawPressureOnThePencilPass() {
        val s = pencil()
        val meshed = ItemMesher.mesh(s)
        assertNotNull(meshed)
        val part = meshed!!.parts.single()
        assertEquals(InkPass.PENCIL, part.pass)
        assertNotNull(part.pencil)
        assertEquals(64, part.color.r)
        assertNotNull(part.mesh.colors)
        val colors = part.mesh.colors!!
        assertEquals(part.mesh.vertexCount, colors.size)
        for (c in colors) {
            assertEquals(64, (c shr 16) and 0xFF)
            assertEquals(64, (c shr 8) and 0xFF)
            assertEquals(64, c and 0xFF)
        }
        val alphas = colors.map { ((it ushr 24) and 0xFF) / 255.0 }
        assertTrue(alphas.any { it > 0.5 })
        assertTrue(alphas.any { it < 0.5 })
        val again = ItemMesher.mesh(s)!!.parts.single().mesh.colors!!
        assertEquals(colors.toList(), again.toList())
        val g = s.geometry()
        val mesh = part.mesh
        var best = -1
        var bestDist = Double.MAX_VALUE
        for (v in 0 until mesh.vertexCount) {
            if (mesh.offsets[2 * v] != 0.0 || mesh.offsets[2 * v + 1] != 0.0) continue
            val d = kotlin.math.hypot(mesh.positions[2 * v] - g.cx(0), mesh.positions[2 * v + 1] - g.cy(0))
            if (d < bestDist) {
                bestDist = d
                best = v
            }
        }
        assertTrue(best >= 0)
        assertEquals(0.0, bestDist, 1e-9)
        assertEquals((g.pw(0) * 255.0).toInt(), (colors[best] ushr 24) and 0xFF)
    }

    @Test fun meshPartitionCoversTheSameSilhouette() {
        val s = pencil()
        val g = s.geometry()
        val n = g.pointCount
        val tol = StrokeTessellator.DEFAULT_TOLERANCE
        val ink = s.renderColor
        fun mesh(from: Int, count: Int) = StrokeTessellator.tessellatePencil(g, from, count, tol, ink) { i -> g.pw(i) }
        val whole = coverageOf(mesh(0, n), 0.5)
        val settled = coverageOf(mesh(0, 80), 0.5)
        val tail = coverageOf(mesh(79, n - 79), 0.5)
        for (c in whole) assertTrue("silhouette cell $c missing from runs", settled.contains(c) || tail.contains(c))
        for (c in settled + tail) {
            assertTrue(
                "run cell $c far outside the silhouette",
                whole.any { kotlin.math.abs(it.first - c.first) <= 1 && kotlin.math.abs(it.second - c.second) <= 1 },
            )
        }
        assertTrue(whole.isNotEmpty())
    }

    private fun coverageOf(mesh: MeshData, cell: Double): Set<Pair<Int, Int>> {
        val out = HashSet<Pair<Int, Int>>()
        val idx = mesh.indices
        var t = 0
        while (t + 2 < idx.size) {
            val ax = mesh.positions[2 * idx[t]]
            val ay = mesh.positions[2 * idx[t] + 1]
            val bx = mesh.positions[2 * idx[t + 1]]
            val by = mesh.positions[2 * idx[t + 1] + 1]
            val cx = mesh.positions[2 * idx[t + 2]]
            val cy = mesh.positions[2 * idx[t + 2] + 1]
            val loX = kotlin.math.floor(minOf(ax, bx, cx) / cell).toInt()
            val hiX = kotlin.math.floor(maxOf(ax, bx, cx) / cell).toInt()
            val loY = kotlin.math.floor(minOf(ay, by, cy) / cell).toInt()
            val hiY = kotlin.math.floor(maxOf(ay, by, cy) / cell).toInt()
            for (gx in loX..hiX) for (gy in loY..hiY) {
                val px = (gx + 0.5) * cell
                val py = (gy + 0.5) * cell
                if (pointInTriangle(px, py, ax, ay, bx, by, cx, cy)) out.add(gx to gy)
            }
            t += 3
        }
        return out
    }

    private fun pointInTriangle(
        px: Double, py: Double,
        ax: Double, ay: Double, bx: Double, by: Double, cx: Double, cy: Double,
    ): Boolean {
        val d1 = (px - bx) * (ay - by) - (ax - bx) * (py - by)
        val d2 = (px - cx) * (by - cy) - (bx - cx) * (py - cy)
        val d3 = (px - ax) * (cy - ay) - (cx - ax) * (py - ay)
        val neg = (d1 < -1e-9) || (d2 < -1e-9) || (d3 < -1e-9)
        val pos = (d1 > 1e-9) || (d2 > 1e-9) || (d3 > 1e-9)
        return !(neg && pos)
    }

    @Test fun joinStationsStayInsideTheSlice() {
        val straight = FloatArray(2 * 4) { (it / 2 * 10).toFloat() }
        assertTrue(ribbonJoinStations(straight, 0, 4).isEmpty())
        assertTrue(ribbonJoinStations(FloatArray(4) { it.toFloat() }, 0, 2).isEmpty())
        val kink = floatArrayOf(0f, 0f, 10f, 0f, 10f, 10f, 20f, 10f)
        assertEquals(listOf(1, 2), ribbonJoinStations(kink, 0, 4))
        assertEquals(listOf(1), ribbonJoinStations(kink, 0, 3))
    }

    @Test fun seamTurnBelongsToTheEarlierRun() {
        val s = Stroke(Tool.PENCIL, ToolDefaults.configFor(Tool.PENCIL))
        s.finished = false
        val pts = listOf(
            Sample(0.0, 0.0, 0.8), Sample(10.0, 0.0, 0.8), Sample(20.0, 0.0, 0.8),
            Sample(30.0, 0.0, 0.8), Sample(40.0, 0.0, 0.8), Sample(50.0, 0.0, 0.8),
            Sample(60.0, 0.0, 0.8), Sample(60.0, 10.0, 0.8), Sample(60.0, 20.0, 0.8),
        )
        for (sm in pts) s.addSample(sm)
        s.finished = true
        val g = s.geometry()
        assertTrue(g.pointCount >= 9)
        val n = g.pointCount
        val seam = 6
        val whole = unionCallsOf(0) { r, _ -> s.paintForTest(r, g, 0, n) }
        assertTrue(whole.none { it.endJoin })
        val first = unionCallsOf(0) { r, _ -> s.paintForTest(r, g, 0, seam + 1) }
        assertTrue("seam turn needs its disc", first.any { it.endJoin })
        val second = unionCallsOf(seam) { r, _ -> s.paintForTest(r, g, seam, n - seam) }
        assertTrue("tail draws no seam disc", second.none { it.endJoin })
        assertTrue("tail starts capless", second.none { it.capStart })
    }

    @Test fun paintPartitionTilesTheRibbonExactlyOnce() {
        val s = pencil()
        val g = s.geometry()
        val n = g.pointCount
        val whole = unionCallsOf(0) { r, _ -> s.paintForTest(r, g, 0, n) }
        val parts = unionCallsOf(0) { r, _ -> s.paintForTest(r, g, 0, 80) } +
            unionCallsOf(79) { r, _ -> s.paintForTest(r, g, 79, n - 79) }
        assertEquals(quadRanges(whole), quadRanges(parts))
        assertEquals(listOf(0 to n - 2), quadRanges(whole))
        assertEquals(stationAlphas(whole), stationAlphas(parts))
        assertEquals(1, whole.count { it.capStart })
        assertEquals(1, whole.count { it.capEnd })
        assertEquals(0, parts.count { it.capStart && it.from != 0 })
        assertEquals(0, parts.count { it.capEnd && it.from + it.count != n })
        assertTrue(whole.isNotEmpty())
    }

    private data class UnionCall(
        val from: Int,
        val count: Int,
        val density: Double,
        val shade: Double,
        val overwrite: Boolean,
        val capStart: Boolean,
        val capEnd: Boolean,
        val endJoin: Boolean,
        val grainSize: Double,
    )

    private fun unionCallsOf(base: Int, paint: (RecordingRibbon, Int) -> Unit): List<UnionCall> {
        val r = RecordingRibbon()
        paint(r, base)
        return r.calls.map { it.copy(from = it.from + base) }
    }

    private fun quadRanges(calls: List<UnionCall>): List<Pair<Int, Int>> {
        val segs = HashSet<Int>()
        for (c in calls) for (i in c.from until c.from + c.count - 1) segs.add(i)
        if (segs.isEmpty()) return emptyList()
        val sorted = segs.sorted()
        val out = ArrayList<Pair<Int, Int>>()
        var a = sorted[0]
        var b = a
        for (s in sorted.drop(1)) {
            if (s == b + 1) b = s else {
                out.add(a to b)
                a = s
                b = s
            }
        }
        out.add(a to b)
        return out
    }

    private fun stationAlphas(calls: List<UnionCall>): Map<Int, Double> {
        val out = HashMap<Int, Double>()
        for (c in calls) {
            assertTrue("pencil bands replace, never composite", c.overwrite)
            for (i in c.from until c.from + c.count) out[i] = c.density
        }
        return out
    }

    @Test fun paintIsDeterministic() {
        val s = pencil()
        val g = s.geometry()
        val a = unionCallsOf(0) { r, _ -> s.paintForTest(r, g, 0, g.pointCount) }
        val b = unionCallsOf(0) { r, _ -> s.paintForTest(r, g, 0, g.pointCount) }
        assertEquals(a, b)
    }

    @Test fun translucentPencilLayersOnce() {
        val s = Stroke(
            Tool.PENCIL,
            ToolDefaults.configFor(Tool.PENCIL).copy(rgba = Rgba(64, 64, 64, 128)),
        )
        s.finished = false
        for (sm in samples(40)) s.addSample(sm)
        s.finished = true
        val r = RecordingRibbon()
        s.paint(r)
        assertEquals(2, r.layers)
        assertTrue(r.calls.isNotEmpty())
        assertEquals(InkPass.PENCIL, ItemMesher.passFor(s))
        assertTrue(!s.wetCacheable)
    }

    @Test fun opaquePencilIsolatesAndReplaces() {
        val s = pencil()
        val r = RecordingRibbon()
        s.paintForTest(r, s.geometry(), 0, s.geometry().pointCount)
        assertEquals(1, r.layers)
        assertEquals(listOf(BlendMode.SRC_OVER), r.blends)
        assertTrue(r.calls.isNotEmpty())
        for (c in r.calls) {
            assertTrue(c.overwrite)
            assertTrue(c.density in 0.0..1.0)
            assertTrue(c.shade in 0.0..1.0)
            assertTrue(c.grainSize > 0.0)
        }
        assertTrue(r.calls.map { it.density }.distinct().size > 1)
    }

    @Test fun liveStrokeTakesThePencilStencilPath() {
        val s = Stroke(Tool.PENCIL, ToolDefaults.configFor(Tool.PENCIL))
        s.finished = false
        for (sm in samples(90)) s.addSample(sm)
        assertTrue(s.wetCacheable)
        assertNotNull(s.wetRibbon)
        assertEquals(InkPass.PENCIL, ItemMesher.passFor(s))
        assertTrue(s.paintBounds() == s.bounds())
        val ribbon = s.wetRibbon!!
        val part = ItemMesher.meshRun(s, ribbon, 0, ribbon.pointCount, 0.0)
        assertNotNull(part)
        assertEquals(InkPass.PENCIL, part!!.pass)
        assertNotNull(part.pencil)
    }

    private fun meanDensity(s: Stroke, g: com.xnotes.core.stroke.StrokeGeometry): Double {
        val calls = unionCallsOf(0) { r, _ -> s.paintForTest(r, g, 0, g.pointCount) }
        assertTrue(calls.isNotEmpty())
        return calls.sumOf { it.density * (it.count - 1).coerceAtLeast(0) } /
            calls.sumOf { (it.count - 1).coerceAtLeast(0).toDouble() }.coerceAtLeast(1.0)
    }

    private fun Stroke.paintForTest(r: Renderer, g: com.xnotes.core.stroke.StrokeGeometry, from: Int, count: Int) {
        paintPencilRuns(r, g, from, count, this.renderColor)
    }

    private class RecordingRibbon : Renderer {
        val calls = ArrayList<UnionCall>()
        var layers = 0
        val blends = ArrayList<BlendMode>()

        override fun save() {}
        override fun restore() {}
        override fun saveLayerAlpha(bounds: com.xnotes.core.geometry.Rect, alpha: Double) { layers++ }
        override fun translate(dx: Double, dy: Double) {}
        override fun scale(sx: Double, sy: Double) {}
        override fun clipRect(rect: com.xnotes.core.geometry.Rect) {}
        override fun clear() {}
        override fun fillBackground(rect: com.xnotes.core.geometry.Rect, color: Rgba) {}
        override fun fillRect(rect: com.xnotes.core.geometry.Rect, color: Rgba) {}
        override fun fillPolygon(points: List<Pt>, color: Rgba, rule: FillRule) {}
        override fun fillCircle(center: Pt, radius: Double, color: Rgba) {}
        override fun fillEllipse(center: Pt, rx: Double, ry: Double, color: Rgba) {}
        override fun fillDiskRibbon(centers: FloatArray, radii: FloatArray, from: Int, count: Int, color: Rgba) {}
        override fun fillRibbonUnion(
            centers: FloatArray,
            radii: FloatArray,
            from: Int,
            count: Int,
            color: Rgba,
            radiusScale: Float,
            capStart: Boolean,
            capEnd: Boolean,
            overwrite: Boolean,
            endJoin: Boolean,
            ox: Double,
            oy: Double,
            density: Double,
            shade: Double,
            grainSize: Double,
        ) {
            calls.add(UnionCall(from, count, density, shade, overwrite, capStart, capEnd, endJoin, grainSize))
        }
        override fun strokeRect(rect: com.xnotes.core.geometry.Rect, pen: com.xnotes.core.pal.Pen) {}
        override fun strokePolyline(points: List<Pt>, pen: com.xnotes.core.pal.Pen) {}
        override fun strokePolygon(points: List<Pt>, pen: com.xnotes.core.pal.Pen) {}
        override fun strokeEllipse(center: Pt, rx: Double, ry: Double, pen: com.xnotes.core.pal.Pen) {}
        override fun drawRaster(raster: com.xnotes.core.pal.RasterSurface, dest: com.xnotes.core.geometry.Rect, src: com.xnotes.core.geometry.Rect?) {}
        override fun drawText(text: String, rect: com.xnotes.core.geometry.Rect, font: com.xnotes.core.pal.FontSpec, color: Rgba, flags: com.xnotes.core.pal.TextFlags) {}
        override fun saveLayerBlended(bounds: com.xnotes.core.geometry.Rect, alpha: Double, blend: BlendMode) {
            layers++
            blends.add(blend)
        }
    }
}
