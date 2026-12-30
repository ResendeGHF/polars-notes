package com.xnotes.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** 3D model parsers, preview rasterizer and PNG marker helpers (pure JVM). */
class Model3DTest {
    private fun tempFile(name: String, bytes: ByteArray): File =
        File.createTempFile("model-test", name).apply { writeBytes(bytes); deleteOnExit() }

    private fun binaryStl(tris: List<Triple<FloatArray, FloatArray, FloatArray>>): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(ByteArray(80))
        val count = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(tris.size).array()
        out.write(count)
        for ((a, b, c) in tris) {
            val buf = ByteBuffer.allocate(50).order(ByteOrder.LITTLE_ENDIAN)
            buf.putFloat(0f).putFloat(0f).putFloat(1f)
            for (v in listOf(a, b, c)) { buf.putFloat(v[0]); buf.putFloat(v[1]); buf.putFloat(v[2]) }
            buf.putShort(0)
            out.write(buf.array())
        }
        return out.toByteArray()
    }

    @Test fun parsesBinaryAndAsciiStlAndNormalizes() {
        val binary = binaryStl(listOf(
            Triple(floatArrayOf(0f, 0f, 0f), floatArrayOf(2f, 0f, 0f), floatArrayOf(0f, 2f, 0f)),
            Triple(floatArrayOf(0f, 0f, 0f), floatArrayOf(0f, 2f, 0f), floatArrayOf(0f, 0f, 2f)),
        ))
        val mesh = Model3DParser.parse(tempFile(".stl", binary), "stl")
        assertEquals(2, mesh.faceCount)
        assertEquals(18, mesh.positions.size)
        var maxAbs = 0f
        for (v in mesh.positions) if (kotlin.math.abs(v) > maxAbs) maxAbs = kotlin.math.abs(v)
        assertTrue(maxAbs <= 1.0001f)
        assertTrue(maxAbs > 0.9f)
        val n0 = floatArrayOf(mesh.normals[0], mesh.normals[1], mesh.normals[2])
        val len = kotlin.math.sqrt(n0[0] * n0[0] + n0[1] * n0[1] + n0[2] * n0[2])
        assertEquals(1f, len, 1e-4f)

        val ascii = """
            solid tri
            facet normal 0 0 1
              outer loop
                vertex 0 0 0
                vertex 2 0 0
                vertex 0 2 0
              endloop
            endfacet
            endsolid tri
        """.trimIndent().toByteArray()
        val asciiMesh = Model3DParser.parse(tempFile(".stl", ascii), "stl")
        assertEquals(1, asciiMesh.faceCount)
    }

    @Test fun parsesObjPolygonsAndNegativeIndices() {
        val obj = """
            # quad + triangle fan
            v 0 0 0
            v 1 0 0
            v 1 1 0
            v 0 1 0
            f 1/1/1 2/2/1 3/3/1 4/4/1
            v 0 0 1
            f -1 -4 -2
        """.trimIndent().toByteArray()
        val mesh = Model3DParser.parse(tempFile(".obj", obj), "obj")
        assertEquals(3, mesh.faceCount) // quad -> 2 triangles, plus one triangle
    }

    @Test fun parsesAsciiAndBinaryLittleEndianPly() {
        val ascii = """
            ply
            format ascii 1.0
            element vertex 4
            property float x
            property float y
            property float z
            element face 2
            property list uchar int vertex_indices
            end_header
            0 0 0
            1 0 0
            1 1 0
            0 1 0
            3 0 1 2
            3 0 2 3
        """.trimIndent().toByteArray()
        val a = Model3DParser.parse(tempFile(".ply", ascii), "ply")
        assertEquals(2, a.faceCount)

        val header = """
            ply
            format binary_little_endian 1.0
            element vertex 4
            property float x
            property float y
            property float z
            element face 2
            property list uchar int vertex_indices
            end_header
        """.trimIndent() + "\n"
        val out = ByteArrayOutputStream()
        out.write(header.toByteArray())
        val buf = ByteBuffer.allocate(4 * 12 + 2 * (1 + 12)).order(ByteOrder.LITTLE_ENDIAN)
        for ((x, y, z) in listOf(Triple(0f, 0f, 0f), Triple(1f, 0f, 0f), Triple(1f, 1f, 0f), Triple(0f, 1f, 0f))) {
            buf.putFloat(x); buf.putFloat(y); buf.putFloat(z)
        }
        buf.put(3); buf.putInt(0); buf.putInt(1); buf.putInt(2)
        buf.put(3); buf.putInt(0); buf.putInt(2); buf.putInt(3)
        out.write(buf.array())
        val b = Model3DParser.parse(tempFile(".ply", out.toByteArray()), "ply")
        assertEquals(2, b.faceCount)
    }

    @Test fun rejectsInvalidModelsAndBounds() {
        val bad = "solid\nvertex 0 0 nope\nendsolid".toByteArray()
        var failed = false
        try { Model3DParser.parse(tempFile(".stl", bad), "stl") } catch (_: Model3DException) { failed = true }
        assertTrue(failed)
        assertFalse(Model3D.isSupportedName("model.step"))
        assertTrue(Model3D.isSupportedName("Teapot.STL"))
        assertTrue(Model3D.isAssetName("assets/model-000.stl"))
        assertFalse(Model3D.isAssetName("assets/model-abc.stl"))
    }

    @Test fun rasterizerDrawsOpaquePixelsAndMarkerRoundTrips() {
        val stl = binaryStl(listOf(
            Triple(floatArrayOf(0f, 0f, 0f), floatArrayOf(2f, 0f, 0f), floatArrayOf(0f, 2f, 0f)),
            Triple(floatArrayOf(0f, 0f, 0f), floatArrayOf(0f, 2f, 0f), floatArrayOf(0f, 0f, 2f)),
        ))
        val mesh = Model3DParser.parse(tempFile(".stl", stl), "stl")
        val pixels = Model3DRaster.render(mesh, 128, 128)
        assertEquals(128 * 128, pixels.size)
        assertTrue(pixels.any { (it ushr 24) and 0xFF > 200 })
        assertTrue(pixels.any { (it ushr 24) and 0xFF == 0 })

        val png = byteArrayOf(
            137.toByte(), 80, 78, 71, 13, 10, 26, 10,
            0, 0, 0, 13, 73, 72, 68, 82,
            0, 0, 0, 1, 0, 0, 0, 1, 8, 6, 0, 0, 0,
            31, 21, 196.toByte(), 137.toByte(),
            0, 0, 0, 0, 73, 69, 78, 68, 174.toByte(), 66, 96, 130.toByte(),
        )
        val marked = Model3DMarker.embed(png, "stl", "Teapot")
        assertTrue(Model3DMarker.hasMarker(marked))
        assertFalse(Model3DMarker.hasMarker(png))
        val markerFile = File.createTempFile("marked", ".png").apply { writeBytes(marked); deleteOnExit() }
        assertTrue(Model3DMarker.hasMarker(markerFile.path))
        assertTrue(Model3DMarker.hitsBadge(100.0, 100.0, 2.0, 86.0, 14.0))
        assertFalse(Model3DMarker.hitsBadge(100.0, 100.0, 2.0, 10.0, 90.0))
    }

    @Test fun cameraOrbitZoomPanMoveState() {
        val cam = ModelCamera()
        val before = cam.snapshot()
        cam.drag(40f, -20f, 2f)
        val afterDrag = cam.snapshot()
        assertTrue(before.qw != afterDrag.qw || before.qx != afterDrag.qx || before.qy != afterDrag.qy)
        cam.zoomBy(2f)
        assertEquals(before.distance / 2f, cam.snapshot().distance, 1e-4f)
        cam.panBy(10f, 5f, 1000)
        val moved = cam.snapshot()
        assertTrue(moved.panX != afterDrag.panX && moved.panY != afterDrag.panY)
        cam.reset()
        assertEquals(before.distance, cam.snapshot().distance, 1e-4f)
    }
}
