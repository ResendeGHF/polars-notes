package com.xnotes.core.model

import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.util.zip.CRC32
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * A raw 3D model kept alongside an [ImageItem]'s static preview image. The item stays a normal
 * movable/resizable picture on the page (so drawing, highlighting, scrolling and exports stay
 * fast); tapping its corner badge opens the model in the native GLES viewer. [file] is the original
 * model file extracted into the note's private work directory, and [format] is one of `stl`, `obj`
 * or `ply`.
 */
class Model3D(
    var file: File?,
    var format: String,
    var title: String,
) {
    val extension: String get() = format.lowercase().ifBlank { "stl" }

    companion object {
        const val MAX_FILE_BYTES = 64L shl 20
        const val MAX_TRIANGLES = 400_000
        const val MAX_VERTICES = 1_000_000
        val FORMATS = setOf("stl", "obj", "ply")
        const val ASSET_PREFIX = "assets/model-"
        private val ASSET_NAME = Regex("^assets/model-\\d{3}\\.(stl|obj|ply)$")

        fun formatForName(name: String): String? {
            val ext = name.substringAfterLast('.', "").lowercase()
            return ext.takeIf { it in FORMATS }
        }

        fun isSupportedName(name: String): Boolean = formatForName(name) != null

        fun isAssetName(name: String): Boolean = ASSET_NAME.matches(name)

        fun assetName(index: Int, format: String): String =
            "$ASSET_PREFIX%03d.%s".format(index, formatForName("x.$format") ?: "stl")
    }
}

/** Thrown while importing/parsing a 3D model; the message is suitable for an error toast. */
class Model3DException(message: String) : Exception(message)

/**
 * A triangle mesh ready for both the CPU preview rasterizer and the GLES viewer. Positions are
 * centered at the origin and uniformly scaled so the largest half-extent is 1. Both arrays hold
 * 9 floats per triangle (3 vertices x xyz); normals are per-face and repeated for the 3 vertices.
 */
class ModelMesh(
    val positions: FloatArray,
    val normals: FloatArray,
    val faceCount: Int,
)

/** Small mutable lunchbox for triangles while parsing; capped by [Model3D.MAX_TRIANGLES]. */
private class TriSink(expected: Int = 1024) {
    var data = FloatArray(maxOf(9, min(expected, Model3D.MAX_TRIANGLES) * 9))
    var count = 0

    fun ensureRoom() {
        if (count >= Model3D.MAX_TRIANGLES) throw Model3DException("The model has too many triangles")
        val need = (count + 1) * 9
        if (need > data.size) {
            val next = min(Model3D.MAX_TRIANGLES * 9, max(need, data.size * 2))
            data = data.copyOf(next)
        }
    }

    fun add(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, cx: Float, cy: Float, cz: Float) {
        ensureRoom()
        val o = count * 9
        data[o] = ax; data[o + 1] = ay; data[o + 2] = az
        data[o + 3] = bx; data[o + 4] = by; data[o + 5] = bz
        data[o + 6] = cx; data[o + 7] = cy; data[o + 8] = cz
        if (!ax.isFinite() || !ay.isFinite() || !az.isFinite() ||
            !bx.isFinite() || !by.isFinite() || !bz.isFinite() ||
            !cx.isFinite() || !cy.isFinite() || !cz.isFinite()
        ) throw Model3DException("The model contains invalid coordinates")
        count++
    }

    fun finish(): ModelMesh {
        if (count <= 0) throw Model3DException("The model has no faces")
        val n = count
        val total = n * 9
        val pos = data.copyOf(total)
        var minX = Float.POSITIVE_INFINITY; var minY = Float.POSITIVE_INFINITY; var minZ = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY; var maxY = Float.NEGATIVE_INFINITY; var maxZ = Float.NEGATIVE_INFINITY
        var i = 0
        while (i < total) {
            val x = pos[i]; val y = pos[i + 1]; val z = pos[i + 2]
            if (x < minX) minX = x; if (x > maxX) maxX = x
            if (y < minY) minY = y; if (y > maxY) maxY = y
            if (z < minZ) minZ = z; if (z > maxZ) maxZ = z
            i += 3
        }
        val cx = (minX + maxX) * 0.5f; val cy = (minY + maxY) * 0.5f; val cz = (minZ + maxZ) * 0.5f
        val half = maxOf(maxX - minX, maxY - minY, maxZ - minZ) * 0.5f
        if (!half.isFinite() || half < 1e-8f) throw Model3DException("The model has no size")
        val inv = 1f / half
        i = 0
        while (i < total) {
            pos[i] = (pos[i] - cx) * inv; pos[i + 1] = (pos[i + 1] - cy) * inv; pos[i + 2] = (pos[i + 2] - cz) * inv
            i += 3
        }
        val normals = FloatArray(total)
        var f = 0
        while (f < n) {
            val o = f * 9
            val ux = pos[o + 3] - pos[o]; val uy = pos[o + 4] - pos[o + 1]; val uz = pos[o + 5] - pos[o + 2]
            val vx = pos[o + 6] - pos[o]; val vy = pos[o + 7] - pos[o + 1]; val vz = pos[o + 8] - pos[o + 2]
            var nx = uy * vz - uz * vy; var ny = uz * vx - ux * vz; var nz = ux * vy - uy * vx
            val len = sqrt(nx * nx + ny * ny + nz * nz)
            if (len > 1e-12f && len.isFinite()) { nx /= len; ny /= len; nz /= len } else { nx = 0f; ny = 0f; nz = 1f }
            normals[o] = nx; normals[o + 1] = ny; normals[o + 2] = nz
            normals[o + 3] = nx; normals[o + 4] = ny; normals[o + 5] = nz
            normals[o + 6] = nx; normals[o + 7] = ny; normals[o + 8] = nz
            f++
        }
        return ModelMesh(pos, normals, n)
    }
}

/**
 * Bounded parsers for the common 3D exchange formats. STL supports binary and ASCII, OBJ supports
 * polygon faces (triangulated on import, materials ignored), and PLY supports ASCII and
 * binary little-endian vertex/face meshes. All reject invalid coordinates, over-cap files and
 * over-cap triangle counts instead of risking unbounded memory or hangs.
 */
object Model3DParser {
    fun parse(file: File, format: String): ModelMesh {
        if (!file.isFile) throw Model3DException("The model file is missing")
        if (file.length() <= 0L || file.length() > Model3D.MAX_FILE_BYTES) throw Model3DException("The model is too large")
        return when (format.lowercase()) {
            "stl" -> parseStl(file)
            "obj" -> parseObj(file)
            "ply" -> parsePly(file)
            else -> throw Model3DException("Unsupported 3D format")
        }
    }

    // --- STL ---

    private fun parseStl(file: File): ModelMesh {
        val length = file.length()
        BufferedInputStream(FileInputStream(file), 256 * 1024).use { input ->
            val head = ByteArray(84)
            val got = readUpTo(input, head, 0, 84)
            if (got >= 84) {
                val count = leInt(head, 80)
                val expected = 84L + count.toLong() * 50L
                if (count in 1..Model3D.MAX_TRIANGLES && expected <= length && length - expected <= 4096L) {
                    return parseBinaryStl(input, count)
                }
            }
        }
        return parseAsciiStl(file)
    }

    private fun parseBinaryStl(input: InputStream, count: Int): ModelMesh {
        val sink = TriSink(count)
        val buf = ByteArray(50)
        for (i in 0 until count) {
            if (!readExactly(input, buf, 0, 50)) throw Model3DException("The STL file is truncated")
            // Bytes 0..11 are the stored facet normal; face normals are recomputed from geometry.
            val ax = leFloat(buf, 12); val ay = leFloat(buf, 16); val az = leFloat(buf, 20)
            val bx = leFloat(buf, 24); val by = leFloat(buf, 28); val bz = leFloat(buf, 32)
            val cx = leFloat(buf, 36); val cy = leFloat(buf, 40); val cz = leFloat(buf, 44)
            sink.add(ax, ay, az, bx, by, bz, cx, cy, cz)
        }
        return sink.finish()
    }

    private fun parseAsciiStl(file: File): ModelMesh {
        val sink = TriSink(4096)
        var tri = FloatArray(9)
        var n = 0
        fun flush() {
            sink.add(tri[0], tri[1], tri[2], tri[3], tri[4], tri[5], tri[6], tri[7], tri[8])
        }
        var sawSolid = false
        var anyData = false
        BufferedReader(InputStreamReader(FileInputStream(file), Charsets.UTF_8), 128 * 1024).use { reader ->
            while (true) {
                val raw = reader.readLine() ?: break
                val line = raw.trim()
                if (line.isEmpty()) continue
                val lower = line.lowercase()
                if (!sawSolid) {
                    if (lower.startsWith("solid")) { sawSolid = true; continue }
                    if (!lower.startsWith("facet") && !lower.startsWith("vertex")) throw Model3DException("Not a valid STL file")
                }
                if (line.length >= 6 && line[0].lowercaseChar() == 'v' && lower.startsWith("vertex")) {
                    val nums = FloatArray(3)
                    if (!parseVertexNumbers(line, 6, nums)) throw Model3DException("Invalid STL vertex")
                    val off = n * 3
                    tri[off] = nums[0]; tri[off + 1] = nums[1]; tri[off + 2] = nums[2]
                    n++
                    anyData = true
                    if (n == 3) { flush(); n = 0 }
                }
            }
        }
        if (!anyData && !sawSolid) throw Model3DException("Not a valid STL file")
        if (n != 0) throw Model3DException("The STL file has an incomplete triangle")
        return sink.finish()
    }

    private fun parseVertexNumbers(line: String, start: Int, out: FloatArray): Boolean {
        var i = start
        val len = line.length
        var count = 0
        while (count < 3) {
            while (i < len && line[i].isWhitespace()) i++
            if (i >= len) return false
            val from = i
            while (i < len && !line[i].isWhitespace()) i++
            val v = line.substring(from, i).toFloatOrNull() ?: return false
            if (!v.isFinite()) return false
            out[count++] = v
        }
        return true
    }

    // --- OBJ ---

    private fun parseObj(file: File): ModelMesh {
        val sink = TriSink(4096)
        val verts = FloatList(3 * 4096)
        BufferedReader(InputStreamReader(FileInputStream(file), Charsets.UTF_8), 128 * 1024).use { reader ->
            while (true) {
                val raw = reader.readLine() ?: break
                val line = raw.trim()
                if (line.isEmpty() || line[0] == '#') continue
                if (line[0] == 'v' && (line.length == 1 || line[1].isWhitespace())) {
                    val parts = splitTokens(line, limit = 5)
                    if (parts.size < 4) continue
                    val x = parts[1].toFloatOrNull() ?: continue
                    val y = parts[2].toFloatOrNull() ?: continue
                    val z = parts[3].toFloatOrNull() ?: continue
                    if (!x.isFinite() || !y.isFinite() || !z.isFinite()) throw Model3DException("Invalid OBJ vertex")
                    if (verts.size / 3 >= Model3D.MAX_VERTICES) throw Model3DException("The model has too many vertices")
                    verts.add(x); verts.add(y); verts.add(z)
                } else if (line[0] == 'f' && (line.length == 1 || line[1].isWhitespace())) {
                    val parts = splitTokens(line, limit = 4096)
                    if (parts.size < 4) continue
                    val indices = IntArray(parts.size - 1)
                    var ic = 0
                    for (k in 1 until parts.size) {
                        val tok = parts[k].substringBefore('/')
                        val rawIndex = tok.toIntOrNull() ?: throw Model3DException("Invalid OBJ face")
                        val vc = verts.size / 3
                        val idx = if (rawIndex > 0) rawIndex - 1 else vc + rawIndex
                        if (idx !in 0 until vc) throw Model3DException("OBJ face index out of range")
                        indices[ic++] = idx
                    }
                    for (k in 1 until ic - 1) {
                        addTriangle(sink, verts, indices[0], indices[k], indices[k + 1])
                    }
                }
            }
        }
        return sink.finish()
    }

    // --- PLY ---

    private enum class PlyFormat { ASCII, BINARY_LE }

    private data class PlyProp(val name: String, val type: String, val listCountType: String?, val listItemType: String?)

    private data class PlyHeader(
        val format: PlyFormat,
        val vertexCount: Int,
        val vertexProps: List<PlyProp>,
        val faceCount: Int,
        val faceProps: List<PlyProp>,
    )

    private fun parsePly(file: File): ModelMesh {
        val input = BufferedInputStream(FileInputStream(file), 128 * 1024)
        input.use { stream ->
            var format: PlyFormat? = null
            var vCount = -1; var fCount = 0
            val vProps = ArrayList<PlyProp>(); val fProps = ArrayList<PlyProp>()
            var element = ""
            var sawPly = false
            while (true) {
                val raw = readAsciiLine(stream) ?: throw Model3DException("Invalid PLY header")
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("comment") || line.startsWith("obj_info")) continue
                val tok = line.split(Regex("\\s+"))
                when (tok.firstOrNull()) {
                    "ply" -> sawPly = true
                    "format" -> format = when (tok.getOrNull(1)) {
                        "ascii" -> PlyFormat.ASCII
                        "binary_little_endian" -> PlyFormat.BINARY_LE
                        else -> throw Model3DException("Unsupported PLY format")
                    }
                    "element" -> {
                        element = tok.getOrNull(1).orEmpty()
                        when (element) {
                            "vertex" -> vCount = tok.getOrNull(2)?.toIntOrNull() ?: throw Model3DException("Invalid PLY header")
                            "face" -> fCount = tok.getOrNull(2)?.toIntOrNull() ?: throw Model3DException("Invalid PLY header")
                            else -> throw Model3DException("Unsupported PLY element")
                        }
                    }
                    "property" -> {
                        if (tok.size >= 5 && tok[1] == "list") {
                            val prop = PlyProp(tok[4], tok[3], tok[2], tok[3])
                            if (element == "vertex") throw Model3DException("Unsupported PLY vertex property")
                            if (element == "face") fProps += prop
                        } else if (tok.size >= 3) {
                            val prop = PlyProp(tok[2], tok[1], null, null)
                            if (element == "vertex") vProps += prop
                            if (element == "face") fProps += prop
                        }
                    }
                    "end_header" -> break
                    else -> {}
                }
            }
            if (!sawPly || format == null || vCount < 0 || vCount > Model3D.MAX_VERTICES || fCount < 0) {
                throw Model3DException("Invalid PLY file")
            }
            val xi = vProps.indexOfFirst { it.name == "x" }
            val yi = vProps.indexOfFirst { it.name == "y" }
            val zi = vProps.indexOfFirst { it.name == "z" }
            if (xi < 0 || yi < 0 || zi < 0) throw Model3DException("PLY is missing vertex positions")
            val verts = FloatList(vCount * 3)
            val sink = TriSink(min(fCount.coerceAtLeast(1), 4096))
            when (format) {
                PlyFormat.ASCII -> parsePlyAscii(stream, vCount, vProps, xi, yi, zi, fCount, fProps, verts, sink)
                PlyFormat.BINARY_LE -> parsePlyBinary(stream, vCount, vProps, xi, yi, zi, fCount, fProps, verts, sink)
            }
            return sink.finish()
        }
    }

    private fun parsePlyAscii(
        stream: InputStream,
        vCount: Int, vProps: List<PlyProp>, xi: Int, yi: Int, zi: Int,
        fCount: Int, fProps: List<PlyProp>, verts: FloatList, sink: TriSink,
    ) {
        for (i in 0 until vCount) {
            val line = readAsciiLine(stream)?.trim().orEmpty()
            val tok = if (line.isEmpty()) emptyList<String>() else line.split(Regex("\\s+"))
            if (tok.size < vProps.size) throw Model3DException("Invalid PLY vertex")
            val x = tok[xi].toFloatOrNull() ?: throw Model3DException("Invalid PLY vertex")
            val y = tok[yi].toFloatOrNull() ?: throw Model3DException("Invalid PLY vertex")
            val z = tok[zi].toFloatOrNull() ?: throw Model3DException("Invalid PLY vertex")
            if (!x.isFinite() || !y.isFinite() || !z.isFinite()) throw Model3DException("Invalid PLY vertex")
            verts.add(x); verts.add(y); verts.add(z)
        }
        val listPropIndex = fProps.indexOfFirst { it.listItemType != null && (it.name == "vertex_indices" || it.name == "vertex_index") }
        if (fCount > 0 && listPropIndex < 0) throw Model3DException("PLY has no face index list")
        for (i in 0 until fCount) {
            val line = readAsciiLine(stream)?.trim().orEmpty()
            val tok = if (line.isEmpty()) emptyList<String>() else line.split(Regex("\\s+"))
            var t = 0
            for ((pi, prop) in fProps.withIndex()) {
                if (prop.listCountType == null) { t++; continue }
                if (t >= tok.size) throw Model3DException("Invalid PLY face")
                val count = tok[t++].toIntOrNull() ?: throw Model3DException("Invalid PLY face")
                if (count < 0 || t + count > tok.size) throw Model3DException("Invalid PLY face")
                if (pi == listPropIndex) {
                    if (count > 100_000) throw Model3DException("PLY face is too large")
                    val arr = IntArray(count)
                    for (k in 0 until count) arr[k] = tok[t + k].toIntOrNull() ?: throw Model3DException("Invalid PLY face index")
                    addPolygon(sink, verts, arr)
                }
                t += count
            }
        }
    }

    private fun parsePlyBinary(
        stream: InputStream,
        vCount: Int, vProps: List<PlyProp>, xi: Int, yi: Int, zi: Int,
        fCount: Int, fProps: List<PlyProp>, verts: FloatList, sink: TriSink,
    ) {
        val offsets = IntArray(vProps.size)
        var record = 0
        for (i in vProps.indices) { offsets[i] = record; record += plyTypeSize(vProps[i].type) }
        if (record <= 0 || record > 4096) throw Model3DException("Invalid PLY vertex layout")
        val vbuf = ByteArray(record)
        for (i in 0 until vCount) {
            if (!readExactly(stream, vbuf, 0, record)) throw Model3DException("PLY file is truncated")
            val x = readPlyScalar(vbuf, offsets[xi], vProps[xi].type).toFloat()
            val y = readPlyScalar(vbuf, offsets[yi], vProps[yi].type).toFloat()
            val z = readPlyScalar(vbuf, offsets[zi], vProps[zi].type).toFloat()
            if (!x.isFinite() || !y.isFinite() || !z.isFinite()) throw Model3DException("Invalid PLY vertex")
            verts.add(x); verts.add(y); verts.add(z)
        }
        val listPropIndex = fProps.indexOfFirst { it.listItemType != null && (it.name == "vertex_indices" || it.name == "vertex_index") }
        if (fCount > 0 && listPropIndex < 0) throw Model3DException("PLY has no face index list")
        for (i in 0 until fCount) {
            for ((pi, prop) in fProps.withIndex()) {
                if (prop.listCountType != null) {
                    val countType = prop.listCountType ?: throw Model3DException("Invalid PLY face")
                    val itemType = prop.listItemType ?: throw Model3DException("Invalid PLY face")
                    val cs = plyTypeSize(countType); val isz = plyTypeSize(itemType)
                    if (cs <= 0 || isz <= 0) throw Model3DException("Unsupported PLY type")
                    val cbuf = ByteArray(cs)
                    if (!readExactly(stream, cbuf, 0, cs)) throw Model3DException("PLY file is truncated")
                    val count = readPlyScalar(cbuf, 0, countType).toInt()
                    if (count < 0 || count > 100_000) throw Model3DException("Invalid PLY face")
                    val ibuf = ByteArray(count * isz)
                    if (!readExactly(stream, ibuf, 0, ibuf.size)) throw Model3DException("PLY file is truncated")
                    if (pi == listPropIndex) {
                        val arr = IntArray(count)
                        for (k in 0 until count) arr[k] = readPlyScalar(ibuf, k * isz, itemType).toInt()
                        addPolygon(sink, verts, arr)
                    }
                } else {
                    val sz = plyTypeSize(prop.type)
                    if (sz <= 0) throw Model3DException("Unsupported PLY type")
                    val skip = ByteArray(sz)
                    if (!readExactly(stream, skip, 0, sz)) throw Model3DException("PLY file is truncated")
                }
            }
        }
    }

    private fun addPolygon(sink: TriSink, verts: FloatList, indices: IntArray) {
        if (indices.size < 3) return
        val vc = verts.size / 3
        for (idx in indices) {
            if (idx !in 0 until vc) throw Model3DException("PLY face index out of range")
        }
        val first = indices[0]
        for (k in 1 until indices.size - 1) addTriangle(sink, verts, first, indices[k], indices[k + 1])
    }

    private fun addTriangle(sink: TriSink, verts: FloatList, a: Int, b: Int, c: Int) {
        val ao = a * 3; val bo = b * 3; val co = c * 3
        sink.add(
            verts[ao], verts[ao + 1], verts[ao + 2],
            verts[bo], verts[bo + 1], verts[bo + 2],
            verts[co], verts[co + 1], verts[co + 2],
        )
    }

    private fun plyTypeSize(type: String): Int = when (type) {
        "char", "int8", "uchar", "uint8" -> 1
        "short", "int16", "ushort", "uint16" -> 2
        "int", "int32", "uint", "uint32", "float", "float32" -> 4
        "double", "float64" -> 8
        else -> 0
    }

    private fun readPlyScalar(buf: ByteArray, off: Int, type: String): Double = when (type) {
        "char", "int8" -> buf[off].toInt().toDouble()
        "uchar", "uint8" -> (buf[off].toInt() and 0xFF).toDouble()
        "short", "int16" -> leShort(buf, off).toDouble()
        "ushort", "uint16" -> (leShort(buf, off) and 0xFFFF).toDouble()
        "int", "int32" -> leInt(buf, off).toDouble()
        "uint", "uint32" -> (leInt(buf, off).toLong() and 0xFFFFFFFFL).toDouble()
        "float", "float32" -> Float.fromBits(leInt(buf, off)).toDouble()
        "double", "float64" -> Double.fromBits(leLong(buf, off))
        else -> throw Model3DException("Unsupported PLY type")
    }

    private fun readAsciiLine(stream: InputStream): String? {
        val sb = StringBuilder(64)
        while (true) {
            val c = stream.read()
            if (c < 0) return if (sb.isEmpty()) null else sb.toString()
            if (c == '\n'.code) return sb.toString().trimEnd('\r')
            if (sb.length >= 4096) throw Model3DException("PLY line is too long")
            sb.append(c.toChar())
        }
    }

    private fun splitTokens(line: String, limit: Int): List<String> {
        val out = ArrayList<String>(min(limit, 16))
        var i = 0
        val n = line.length
        while (i < n && out.size < limit) {
            while (i < n && line[i].isWhitespace()) i++
            if (i >= n) break
            val from = i
            while (i < n && !line[i].isWhitespace()) i++
            out.add(line.substring(from, i))
        }
        return out
    }

    private fun readUpTo(input: InputStream, buf: ByteArray, off: Int, len: Int): Int {
        var read = 0
        while (read < len) {
            val n = input.read(buf, off + read, len - read)
            if (n <= 0) break
            read += n
        }
        return read
    }

    private fun readExactly(input: InputStream, buf: ByteArray, off: Int, len: Int): Boolean =
        readUpTo(input, buf, off, len) == len

    private fun leShort(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)

    private fun leInt(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8) or
            ((b[o + 2].toInt() and 0xFF) shl 16) or ((b[o + 3].toInt() and 0xFF) shl 24)

    private fun leLong(b: ByteArray, o: Int): Long =
        (leInt(b, o).toLong() and 0xFFFFFFFFL) or (leInt(b, o + 4).toLong() shl 32)

    private fun leFloat(b: ByteArray, o: Int): Float = Float.fromBits(leInt(b, o))

    private class FloatList(capacity: Int) {
        var data = FloatArray(maxOf(3, capacity))
        var size = 0
        operator fun get(i: Int): Float = data[i]
        fun add(v: Float) {
            if (size >= data.size) data = data.copyOf(data.size * 2)
            data[size++] = v
        }
    }
}

/**
 * Camera state shared by the CPU preview rasterizer and the GLES viewer: a quaternion orbit, a
 * perspective distance/zoom and a screen-plane pan. Methods are synchronized because touch input
 * updates it on the UI thread while the GL thread reads a snapshot each frame.
 */
class ModelCamera {
    private var qw = 1.0; private var qx = 0.0; private var qy = 0.0; private var qz = 0.0
    private var distance = 3.4f
    private var panX = 0f; private var panY = 0f

    init { reset() }

    @Synchronized
    fun reset() {
        val q = defaultQuat()
        qw = q[0]; qx = q[1]; qy = q[2]; qz = q[3]
        distance = 3.4f
        panX = 0f; panY = 0f
    }

    @Synchronized
    fun snapshot(): Snapshot = Snapshot(qw, qx, qy, qz, distance, panX, panY)

    @Synchronized
    fun drag(dxPx: Float, dyPx: Float, density: Float) {
        if (!dxPx.isFinite() || !dyPx.isFinite() || !density.isFinite() || density <= 0f) return
        val k = (0.5 * Math.PI / 180.0) / density
        val yaw = axisAngle(0.0, 0.0, 1.0, dxPx * k)
        val pitch = axisAngle(1.0, 0.0, 0.0, -dyPx * k)
        val q = quatMul(quatMul(pitch, doubleArrayOf(qw, qx, qy, qz)), yaw)
        qw = q[0]; qx = q[1]; qy = q[2]; qz = q[3]
    }

    @Synchronized
    fun zoomBy(factor: Float) {
        if (!factor.isFinite() || factor <= 0f) return
        distance = (distance / factor).coerceIn(1.35f, 12f)
    }

    @Synchronized
    fun panBy(dxPx: Float, dyPx: Float, viewHeight: Int) {
        if (!dxPx.isFinite() || !dyPx.isFinite() || viewHeight <= 0) return
        val k = (2.0 * distance * tan(FOV_RAD * 0.5) / viewHeight).toFloat()
        panX += dxPx * k
        panY -= dyPx * k
    }

    data class Snapshot(val qw: Double, val qx: Double, val qy: Double, val qz: Double, val distance: Float, val panX: Float, val panY: Float) {
        /** Row-major 3x3 rotation matrix. */
        fun rotation(): DoubleArray = quatMatrix(qw, qx, qy, qz)
    }

    companion object {
        const val FOV_DEG = 45.0
        const val FOV_RAD = FOV_DEG * Math.PI / 180.0
        val FOCAL = (1.0 / tan(FOV_RAD * 0.5)).toFloat()
        private const val NEAR = 0.1f
        private const val FAR = 60f

        private fun defaultQuat(): DoubleArray {
            // The app's isometric math view: a slight pitch over a three-quarter yaw.
            val pitch = axisAngle(1.0, 0.0, 0.0, -0.46)
            val yaw = axisAngle(0.0, 0.0, 1.0, 0.72 + Math.PI)
            return quatMul(pitch, yaw)
        }

        private fun axisAngle(ax: Double, ay: Double, az: Double, angle: Double): DoubleArray {
            val n = sqrt(ax * ax + ay * ay + az * az)
            if (n < 1e-12) return doubleArrayOf(1.0, 0.0, 0.0, 0.0)
            val h = angle * 0.5
            val s = sin(h) / n
            return normalize(doubleArrayOf(cos(h), ax * s, ay * s, az * s))
        }

        private fun normalize(q: DoubleArray): DoubleArray {
            val n = sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3])
            if (n < 1e-12) return doubleArrayOf(1.0, 0.0, 0.0, 0.0)
            return doubleArrayOf(q[0] / n, q[1] / n, q[2] / n, q[3] / n)
        }

        private fun quatMul(a: DoubleArray, b: DoubleArray): DoubleArray = normalize(
            doubleArrayOf(
                a[0] * b[0] - a[1] * b[1] - a[2] * b[2] - a[3] * b[3],
                a[0] * b[1] + a[1] * b[0] + a[2] * b[3] - a[3] * b[2],
                a[0] * b[2] - a[1] * b[3] + a[2] * b[0] + a[3] * b[1],
                a[0] * b[3] + a[1] * b[2] - a[2] * b[1] + a[3] * b[0],
            ),
        )

        private fun quatMatrix(w0: Double, x0: Double, y0: Double, z0: Double): DoubleArray {
            val q = normalize(doubleArrayOf(w0, x0, y0, z0))
            val w = q[0]; val x = q[1]; val y = q[2]; val z = q[3]
            return doubleArrayOf(
                1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w),
                2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w),
                2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y),
            )
        }

        /** Column-major 4x4 view matrix (rotation + pan + camera distance) for GLES. */
        fun viewMatrix(s: Snapshot): FloatArray {
            val m = s.rotation()
            val out = FloatArray(16)
            out[0] = m[0].toFloat(); out[1] = m[3].toFloat(); out[2] = m[6].toFloat()
            out[4] = m[1].toFloat(); out[5] = m[4].toFloat(); out[6] = m[7].toFloat()
            out[8] = m[2].toFloat(); out[9] = m[5].toFloat(); out[10] = m[8].toFloat()
            out[12] = s.panX; out[13] = s.panY; out[14] = -s.distance; out[15] = 1f
            return out
        }

        /** Column-major perspective projection matrix for [aspect] = width / height. */
        fun projectionMatrix(aspect: Float): FloatArray {
            val a = if (aspect.isFinite() && aspect > 0.01f) aspect else 1f
            val f = FOCAL
            val out = FloatArray(16)
            out[0] = f / a
            out[5] = f
            out[10] = (FAR + NEAR) / (NEAR - FAR)
            out[11] = -1f
            out[14] = (2f * FAR * NEAR) / (NEAR - FAR)
            return out
        }
    }
}

/**
 * Pure-Kotlin software rasterizer for the static canvas preview: projects the normalized mesh with
 * [ModelCamera]'s default isometric view, flat-shades with a two-sided Lambert + highlight term and
 * z-buffers into a transparent ARGB bitmap. 2x supersampling keeps edges smooth; the largest
 * meshes drop to 1x to stay responsive during import.
 */
object Model3DRaster {
    private const val BASE_R = 0.54f
    private const val BASE_G = 0.72f
    private const val BASE_B = 0.94f

    fun render(mesh: ModelMesh, width: Int = 640, height: Int = 640): IntArray {
        val ow = width.coerceIn(64, 2048)
        val oh = height.coerceIn(64, 2048)
        val ss = if (mesh.faceCount > 120_000) 1 else 2
        val w = ow * ss
        val h = oh * ss
        val cam = ModelCamera().snapshot()
        val rot = cam.rotation()
        val f = ModelCamera.FOCAL
        val dist = cam.distance
        val aspect = w.toFloat() / h.toFloat()
        val fx = f / aspect
        val lightX = 0.36f; val lightY = 0.55f; val lightZ = 0.75f
        val ll = sqrt(lightX * lightX + lightY * lightY + lightZ * lightZ)
        val lx = lightX / ll; val ly = lightY / ll; val lz = lightZ / ll
        val zBuf = FloatArray(w * h)
        val pixels = IntArray(w * h)
        val pos = mesh.positions
        val norms = mesh.normals
        val cx = w * 0.5f; val cy = h * 0.5f
        val sxScale = w * 0.5f; val syScale = h * 0.5f
        val r00 = rot[0].toFloat(); val r01 = rot[1].toFloat(); val r02 = rot[2].toFloat()
        val r10 = rot[3].toFloat(); val r11 = rot[4].toFloat(); val r12 = rot[5].toFloat()
        val r20 = rot[6].toFloat(); val r21 = rot[7].toFloat(); val r22 = rot[8].toFloat()
        var fIndex = 0
        while (fIndex < mesh.faceCount) {
            val o = fIndex * 9
            val ax = pos[o]; val ay = pos[o + 1]; val az = pos[o + 2]
            val bx = pos[o + 3]; val by = pos[o + 4]; val bz = pos[o + 5]
            val cx3 = pos[o + 6]; val cy3 = pos[o + 7]; val cz3 = pos[o + 8]
            val vax = r00 * ax + r01 * ay + r02 * az + cam.panX
            val vay = r10 * ax + r11 * ay + r12 * az + cam.panY
            val vaz = r20 * ax + r21 * ay + r22 * az
            val vbx = r00 * bx + r01 * by + r02 * bz + cam.panX
            val vby = r10 * bx + r11 * by + r12 * bz + cam.panY
            val vbz = r20 * bx + r21 * by + r22 * bz
            val vcx = r00 * cx3 + r01 * cy3 + r02 * cz3 + cam.panX
            val vcy = r10 * cx3 + r11 * cy3 + r12 * cz3 + cam.panY
            val vcz = r20 * cx3 + r21 * cy3 + r22 * cz3
            val da = dist - vaz; val db = dist - vbz; val dc = dist - vcz
            if (da <= 0.05f || db <= 0.05f || dc <= 0.05f) { fIndex++; continue }
            val x0 = cx + (vax * fx / da) * sxScale
            val y0 = cy - (vay * f / da) * syScale
            val x1 = cx + (vbx * fx / db) * sxScale
            val y1 = cy - (vby * f / db) * syScale
            val x2 = cx + (vcx * fx / dc) * sxScale
            val y2 = cy - (vcy * f / dc) * syScale
            val area = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0)
            if (!area.isFinite() || abs(area) < 1e-4f) { fIndex++; continue }
            val minX = max(0, kotlin.math.floor(minOf(x0, x1, x2)).toInt())
            val maxX = min(w - 1, kotlin.math.ceil(maxOf(x0, x1, x2)).toInt())
            val minY = max(0, kotlin.math.floor(minOf(y0, y1, y2)).toInt())
            val maxY = min(h - 1, kotlin.math.ceil(maxOf(y0, y1, y2)).toInt())
            if (minX <= maxX && minY <= maxY) {
                val nx0 = norms[o]; val ny0 = norms[o + 1]; val nz0 = norms[o + 2]
                val nx = r00 * nx0 + r01 * ny0 + r02 * nz0
                val ny = r10 * nx0 + r11 * ny0 + r12 * nz0
                val nz = r20 * nx0 + r21 * ny0 + r22 * nz0
                val nl = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-6f)
                val diff = abs((nx * lx + ny * ly + nz * lz) / nl)
                val hx = lx; val hy = ly; val hz = lz + 1f
                val hl = sqrt(hx * hx + hy * hy + hz * hz)
                val facing = abs((nx * hx + ny * hy + nz * hz) / (nl * hl))
                val spec = if (facing > 0f) facing.pow(22f) * 0.32f else 0f
                val shade = (0.34f + 0.72f * diff + spec).coerceIn(0.25f, 1.35f)
                val rr = (BASE_R * shade * 255f).toInt().coerceIn(0, 255)
                val gg = (BASE_G * shade * 255f).toInt().coerceIn(0, 255)
                val bb = (BASE_B * shade * 255f).toInt().coerceIn(0, 255)
                val color = (0xFF shl 24) or (rr shl 16) or (gg shl 8) or bb
                val invArea = 1f / area
                val invDa = 1f / da; val invDb = 1f / db; val invDc = 1f / dc
                var py = minY
                while (py <= maxY) {
                    val y = py + 0.5f
                    var px = minX
                    val rowBase = py * w
                    while (px <= maxX) {
                        val x = px + 0.5f
                        val w0 = ((x1 - x) * (y2 - y) - (x2 - x) * (y1 - y)) * invArea
                        val w1 = ((x2 - x) * (y0 - y) - (x0 - x) * (y2 - y)) * invArea
                        val w2 = 1f - w0 - w1
                        if (w0 >= -1e-4f && w1 >= -1e-4f && w2 >= -1e-4f) {
                            val invDepth = w0 * invDa + w1 * invDb + w2 * invDc
                            val idx = rowBase + px
                            if (invDepth > zBuf[idx]) {
                                zBuf[idx] = invDepth
                                pixels[idx] = color
                            }
                        }
                        px++
                    }
                    py++
                }
            }
            fIndex++
        }
        if (ss == 1) return pixels
        val out = IntArray(ow * oh)
        var oy = 0
        while (oy < oh) {
            var ox = 0
            while (ox < ow) {
                var aSum = 0f; var rSum = 0f; var gSum = 0f; var bSum = 0f
                var sy = 0
                while (sy < ss) {
                    val row = (oy * ss + sy) * w + ox * ss
                    var sx = 0
                    while (sx < ss) {
                        val p = pixels[row + sx]
                        val a = ((p ushr 24) and 0xFF) / 255f
                        if (a > 0f) {
                            aSum += a
                            rSum += ((p ushr 16) and 0xFF) * a
                            gSum += ((p ushr 8) and 0xFF) * a
                            bSum += (p and 0xFF) * a
                        }
                        sx++
                    }
                    sy++
                }
                if (aSum > 0f) {
                    val a = aSum / (ss * ss)
                    val rr = (rSum / aSum).toInt().coerceIn(0, 255)
                    val gg = (gSum / aSum).toInt().coerceIn(0, 255)
                    val bb = (bSum / aSum).toInt().coerceIn(0, 255)
                    out[oy * ow + ox] = ((a * 255f).toInt().coerceIn(0, 255) shl 24) or (rr shl 16) or (gg shl 8) or bb
                }
                ox++
            }
            oy++
        }
        return out
    }
}

/**
 * PNG iTXt marker that turns an ordinary preview picture into an interactive 3D frame. The marker
 * is tiny and additive; unlike a model or codec change it travels with the image bytes, so copies,
 * crops/re-encodes and old readers behave predictably. The badge geometry is shared by the
 * renderer and the canvas tap hit-test.
 */
object Model3DMarker {
    const val KEYWORD = "xnotes-model3d"

    private data class Entry(val mtime: Long, val has: Boolean)
    private val cache = object : LinkedHashMap<String, Entry>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>): Boolean = size > 128
    }

    /** Embeds the marker iTXt chunk right after IHDR; non-PNG bytes are returned unchanged. */
    fun embed(png: ByteArray, format: String = "stl", title: String = ""): ByteArray {
        if (!isPng(png)) return png
        val text = buildString {
            append("{\"format\":\"").append(format.filter { it.isLetterOrDigit() }.take(8)).append("\",\"title\":\"")
            append(title.take(120).replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " "))
            append("\"}")
        }.toByteArray(Charsets.UTF_8)
        val kw = KEYWORD.toByteArray(Charsets.US_ASCII)
        val data = ByteArray(kw.size + 1 + 4 + text.size)
        var o = 0
        kw.copyInto(data, o); o += kw.size
        data[o++] = 0; data[o++] = 0; data[o++] = 0; data[o++] = 0; data[o++] = 0
        text.copyInto(data, o)
        val chunk = ByteArray(4 + 4 + data.size + 4)
        putInt(chunk, 0, data.size)
        "iTXt".toByteArray(Charsets.US_ASCII).copyInto(chunk, 4)
        data.copyInto(chunk, 8)
        val crc = CRC32()
        crc.update(chunk, 4, 4 + data.size)
        putInt(chunk, 8 + data.size, crc.value.toInt())
        var pos = 8
        val ihdrLen = getInt(png, pos)
        pos += 4 + 4 + ihdrLen + 4
        val out = ByteArray(png.size + chunk.size)
        png.copyInto(out, 0, 0, pos)
        chunk.copyInto(out, pos)
        png.copyInto(out, pos + chunk.size, pos, png.size)
        return out
    }

    @Synchronized
    fun hasMarker(path: String): Boolean {
        val mtime = runCatching { java.io.File(path).lastModified() }.getOrDefault(0L)
        cache[path]?.takeIf { it.mtime == mtime }?.let { return it.has }
        val has = runCatching { hasMarker(java.io.File(path).readBytes()) }.getOrDefault(false)
        cache[path] = Entry(mtime, has)
        return has
    }

    fun hasMarker(png: ByteArray): Boolean {
        if (!isPng(png)) return false
        var pos = 8
        val end = min(png.size, 262_144)
        while (pos + 8 <= png.size && pos < end) {
            val len = getInt(png, pos)
            if (len < 0 || pos + 12 + len > png.size) return false
            val type = String(png, pos + 4, 4, Charsets.US_ASCII)
            if (type == "iTXt") {
                val at = pos + 8
                var p = at
                val stop = at + len
                while (p < stop && png[p] != 0.toByte()) p++
                if (p < stop && String(png, at, p - at, Charsets.US_ASCII) == KEYWORD) return true
            }
            if (type == "IEND") return false
            pos += 12 + len
        }
        return false
    }

    /** Badge centre and radius in destination content units, top-right corner. */
    fun badge(destW: Double, destH: Double, pxPerUnit: Double): Triple<Double, Double, Double> {
        val r = max(0.10 * min(destW, destH), 17.0 / pxPerUnit.coerceAtLeast(1e-9))
        return Triple(destW - r * 1.4, r * 1.4, r)
    }

    fun hitsBadge(destW: Double, destH: Double, pxPerUnit: Double, x: Double, y: Double): Boolean {
        val (bx, by, r) = badge(destW, destH, pxPerUnit)
        val dx = x - bx; val dy = y - by
        val touch = r + 6.0 / pxPerUnit.coerceAtLeast(1e-9)
        return dx * dx + dy * dy <= touch * touch
    }

    private fun isPng(png: ByteArray): Boolean {
        if (png.size < 8 + 12 + 4) return false
        val sig = byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10)
        if (!png.copyOf(8).contentEquals(sig)) return false
        return String(png, 12, 4, Charsets.US_ASCII) == "IHDR"
    }

    private fun getInt(b: ByteArray, at: Int): Int =
        ((b[at].toInt() and 0xFF) shl 24) or ((b[at + 1].toInt() and 0xFF) shl 16) or
            ((b[at + 2].toInt() and 0xFF) shl 8) or (b[at + 3].toInt() and 0xFF)

    private fun putInt(b: ByteArray, at: Int, v: Int) {
        b[at] = (v ushr 24).toByte(); b[at + 1] = (v ushr 16).toByte()
        b[at + 2] = (v ushr 8).toByte(); b[at + 3] = v.toByte()
    }
}
