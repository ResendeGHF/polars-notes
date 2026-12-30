package com.xnotes.gl

import android.opengl.GLES30
import com.xnotes.core.geometry.Rect
import com.xnotes.core.model.Rgba
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Solid and outlined rectangles in device space, for the minimap panel and the markers on it.
 *
 * The minimap is drawn from item bounds rather than from the scene's own geometry. Re-running the
 * whole scene through a second transform would cost a second full pass of everything visible on a
 * canvas that may hold a great deal; a dot per item conveys where the work is at a hundredth of
 * the cost, and at minimap scale a stroke is a dot anyway.
 *
 * All rectangles of a frame (panel, outlines, up to hundreds of dots) are staged into one vertex
 * buffer with per-vertex colour and submitted as a single draw call. Previously every dot was its
 * own uniform update + draw call, so a full minimap cost ~250 GL calls per frame.
 */
class MinimapShader(contextGen: Int) {

    private val program = GlProgram.build(VERTEX_SRC, FRAGMENT_SRC, contextGen)

    private val attribPos = program.attrib("aPos")
    private val attribColor = program.attrib("aColor")

    /** Current quad buffer in clip-space positions + straight RGBA floats. */
    private var capacity = 256 * RECT_BYTES
    private var buffer: ByteBuffer = ByteBuffer.allocateDirect(capacity).order(ByteOrder.nativeOrder())
    private var vbo = 0
    private var viewW = 1f
    private var viewH = 1f

    init {
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        vbo = ids[0]
    }

    val contextGen: Int get() = program.contextGen

    fun release() {
        if (vbo != 0) GLES30.glDeleteBuffers(1, intArrayOf(vbo), 0)
        vbo = 0
        program.release()
    }

    /** Start a batch for a viewport in device pixels. */
    fun begin(viewportW: Int, viewportH: Int) {
        viewW = viewportW.coerceAtLeast(1).toFloat()
        viewH = viewportH.coerceAtLeast(1).toFloat()
        buffer.clear()
    }

    /** Fill [rect] (device pixels, y down) with [color] in the current batch. */
    fun fill(rect: Rect, color: Rgba) = fillPx(rect.left, rect.top, rect.right, rect.bottom, color)

    /** Fill a device-pixel box given by its edges, avoiding a temporary [Rect] on the per-frame path. */
    fun fillPx(left: Double, top: Double, right: Double, bottom: Double, color: Rgba) {
        if (right <= left || bottom <= top) return
        ensureRoom()
        val x0 = (left / viewW * 2.0 - 1.0).toFloat()
        val y0 = (1.0 - top / viewH * 2.0).toFloat()
        val x1 = (right / viewW * 2.0 - 1.0).toFloat()
        val y1 = (1.0 - bottom / viewH * 2.0).toFloat()
        val r = color.r / 255f
        val g = color.g / 255f
        val b = color.b / 255f
        val a = color.a / 255f
        // Two triangles for the quad (same vertex order as the old triangle strip).
        vertex(x0, y0, r, g, b, a)
        vertex(x1, y0, r, g, b, a)
        vertex(x0, y1, r, g, b, a)
        vertex(x1, y0, r, g, b, a)
        vertex(x1, y1, r, g, b, a)
        vertex(x0, y1, r, g, b, a)
    }

    /** Outline [rect] with a [width]-pixel border, as four fills in the current batch. */
    fun outline(rect: Rect, width: Double, color: Rgba) =
        outlinePx(rect.left, rect.top, rect.right, rect.bottom, width, color)

    /** Outline a device-pixel box given by its edges. */
    fun outlinePx(left: Double, top: Double, right: Double, bottom: Double, width: Double, color: Rgba) {
        fillPx(left, top, right, top + width, color)
        fillPx(left, bottom - width, right, bottom, color)
        fillPx(left, top, left + width, bottom, color)
        fillPx(right - width, top, right, bottom, color)
    }

    /** Upload and draw everything staged since [begin] in one call. */
    fun flush() {
        val bytes = buffer.position()
        if (bytes < STRIDE || vbo == 0) return
        buffer.flip()
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        // Orphan the previous buffer so the GPU never stalls on an in-flight present.
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, bytes, null, GLES30.GL_STREAM_DRAW)
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, bytes, buffer)

        program.use()
        if (attribPos >= 0) {
            GLES30.glEnableVertexAttribArray(attribPos)
            GLES30.glVertexAttribPointer(attribPos, 2, GLES30.GL_FLOAT, false, STRIDE, 0)
        }
        if (attribColor >= 0) {
            GLES30.glEnableVertexAttribArray(attribColor)
            GLES30.glVertexAttribPointer(attribColor, 4, GLES30.GL_FLOAT, false, STRIDE, 8)
        }
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, bytes / STRIDE)
        if (attribPos >= 0) GLES30.glDisableVertexAttribArray(attribPos)
        if (attribColor >= 0) GLES30.glDisableVertexAttribArray(attribColor)
    }

    private fun vertex(x: Float, y: Float, r: Float, g: Float, b: Float, a: Float) {
        buffer.putFloat(x)
        buffer.putFloat(y)
        buffer.putFloat(r)
        buffer.putFloat(g)
        buffer.putFloat(b)
        buffer.putFloat(a)
    }

    private fun ensureRoom() {
        if (buffer.remaining() >= RECT_BYTES) return
        while (capacity - buffer.position() < RECT_BYTES) capacity *= 2
        val grown = ByteBuffer.allocateDirect(capacity).order(ByteOrder.nativeOrder())
        buffer.flip()
        grown.put(buffer)
        buffer = grown
    }

    companion object {
        private const val FLOATS_PER_VERTEX = 6
        private const val VERTICES_PER_RECT = 6
        private const val STRIDE = FLOATS_PER_VERTEX * 4
        private const val RECT_BYTES = VERTICES_PER_RECT * STRIDE

        private val VERTEX_SRC = """#version 300 es
            in vec2 aPos;
            in vec4 aColor;
            out vec4 vColor;
            void main() {
                gl_Position = vec4(aPos, 0.0, 1.0);
                vColor = aColor;
            }
        """.trimIndent()

        private val FRAGMENT_SRC = """#version 300 es
            precision mediump float;
            in vec4 vColor;
            out vec4 fragColor;
            void main() { fragColor = vColor; }
        """.trimIndent()
    }
}
