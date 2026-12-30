package com.xnotes.gl

import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Analytic tapered-capsule SDF renderer for [GlWetPadInk].
 *
 * Draws round-nib wet ink directly into FBO 0 (the front buffer) with smooth 1-pixel
 * analytic antialiasing, skipping offscreen MSAA framebuffers, resolves, and blits.
 * Each segment is 1 instanced quad (28 bytes/instance) with zero CPU disc tessellation.
 */
class CapsuleShader(contextGen: Int) {

    private val program = GlProgram.build(VERTEX_SRC, FRAGMENT_SRC, contextGen)
    val contextGen: Int get() = program.contextGen

    private val attribP0 = program.attrib("aP0")
    private val attribP1 = program.attrib("aP1")
    private val attribRadii = program.attrib("aRadii")
    private val attribColor = program.attrib("aColor")
    private val uSurface = program.uniform("uSurface")

    private var vbo = 0
    private var capacity = 256
    private var buffer: ByteBuffer = ByteBuffer.allocateDirect(capacity * STRIDE).order(ByteOrder.nativeOrder())

    init {
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        vbo = ids[0]
    }

    fun release() {
        if (vbo != 0) GLES30.glDeleteBuffers(1, intArrayOf(vbo), 0)
        vbo = 0
        program.release()
    }

    /** Reset staging buffer before pushing capsules for the current damage rect. */
    fun beginBatch() {
        buffer.clear()
    }

    /** Append one viewport-space capsule `(x0, y0, r0) -> (x1, y1, r1)` with packed ARGB color. */
    fun push(x0: Float, y0: Float, r0: Float, x1: Float, y1: Float, r1: Float, r: Byte, g: Byte, b: Byte, a: Byte) {
        if (buffer.remaining() < STRIDE) {
            val pos = buffer.position()
            capacity *= 2
            val grown = ByteBuffer.allocateDirect(capacity * STRIDE).order(ByteOrder.nativeOrder())
            buffer.flip()
            grown.put(buffer)
            grown.position(pos)
            buffer = grown
        }
        buffer.putFloat(x0)
        buffer.putFloat(y0)
        buffer.putFloat(x1)
        buffer.putFloat(y1)
        buffer.putFloat(r0)
        buffer.putFloat(r1)
        buffer.put(r)
        buffer.put(g)
        buffer.put(b)
        buffer.put(a)
    }

    /** Upload and draw all pushed capsules directly into the currently bound framebuffer. */
    fun flush(surfaceW: Int, surfaceH: Int) {
        val bytes = buffer.position()
        val count = bytes / STRIDE
        if (count <= 0 || vbo == 0) return

        buffer.flip()
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        // Orphan the previous buffer so Mali/Adreno never stalls on an in-flight present.
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, bytes, null, GLES30.GL_STREAM_DRAW)
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, bytes, buffer)

        program.use()
        program.set(uSurface, surfaceW.toFloat(), surfaceH.toFloat())

        if (attribP0 >= 0) {
            GLES30.glEnableVertexAttribArray(attribP0)
            GLES30.glVertexAttribPointer(attribP0, 2, GLES30.GL_FLOAT, false, STRIDE, 0)
            GLES30.glVertexAttribDivisor(attribP0, 1)
        }
        if (attribP1 >= 0) {
            GLES30.glEnableVertexAttribArray(attribP1)
            GLES30.glVertexAttribPointer(attribP1, 2, GLES30.GL_FLOAT, false, STRIDE, 8)
            GLES30.glVertexAttribDivisor(attribP1, 1)
        }
        if (attribRadii >= 0) {
            GLES30.glEnableVertexAttribArray(attribRadii)
            GLES30.glVertexAttribPointer(attribRadii, 2, GLES30.GL_FLOAT, false, STRIDE, 16)
            GLES30.glVertexAttribDivisor(attribRadii, 1)
        }
        if (attribColor >= 0) {
            GLES30.glEnableVertexAttribArray(attribColor)
            GLES30.glVertexAttribPointer(attribColor, 4, GLES30.GL_UNSIGNED_BYTE, true, STRIDE, 24)
            GLES30.glVertexAttribDivisor(attribColor, 1)
        }

        GLES30.glDrawArraysInstanced(GLES30.GL_TRIANGLE_STRIP, 0, 4, count)

        if (attribP0 >= 0) {
            GLES30.glVertexAttribDivisor(attribP0, 0)
            GLES30.glDisableVertexAttribArray(attribP0)
        }
        if (attribP1 >= 0) {
            GLES30.glVertexAttribDivisor(attribP1, 0)
            GLES30.glDisableVertexAttribArray(attribP1)
        }
        if (attribRadii >= 0) {
            GLES30.glVertexAttribDivisor(attribRadii, 0)
            GLES30.glDisableVertexAttribArray(attribRadii)
        }
        if (attribColor >= 0) {
            GLES30.glVertexAttribDivisor(attribColor, 0)
            GLES30.glDisableVertexAttribArray(attribColor)
        }
    }

    companion object {
        private const val STRIDE = 28

        private val VERTEX_SRC = """#version 300 es
            in vec2 aP0;
            in vec2 aP1;
            in vec2 aRadii;
            in vec4 aColor;

            uniform vec2 uSurface;

            out vec2 vPos;
            out vec2 vP0;
            out vec2 vP1;
            out vec2 vRadii;
            out vec4 vColor;

            void main() {
                float r0 = max(aRadii.x, 0.5);
                float r1 = max(aRadii.y, 0.5);
                vec2 lo = min(aP0 - vec2(r0), aP1 - vec2(r1)) - vec2(1.5);
                vec2 hi = max(aP0 + vec2(r0), aP1 + vec2(r1)) + vec2(1.5);

                float fx = float(gl_VertexID & 1);
                float fy = float((gl_VertexID >> 1) & 1);
                vec2 pos = mix(lo, hi, vec2(fx, fy));

                vPos = pos;
                vP0 = aP0;
                vP1 = aP1;
                vRadii = aRadii;
                vColor = aColor;

                gl_Position = vec4(
                    pos.x / uSurface.x * 2.0 - 1.0,
                    1.0 - pos.y / uSurface.y * 2.0,
                    0.0, 1.0
                );
            }
        """.trimIndent()

        private val FRAGMENT_SRC = """#version 300 es
            precision highp float;

            in vec2 vPos;
            in vec2 vP0;
            in vec2 vP1;
            in vec2 vRadii;
            in vec4 vColor;

            out vec4 fragColor;

            void main() {
                vec2 ba = vP1 - vP0;
                vec2 pa = vPos - vP0;
                float l2 = dot(ba, ba);
                float h = l2 > 1e-6 ? clamp(dot(pa, ba) / l2, 0.0, 1.0) : 0.0;
                float rRaw = mix(vRadii.x, vRadii.y, h);
                float r = max(rRaw, 0.5);
                float fade = rRaw < 0.5 ? (rRaw / 0.5) : 1.0;
                float d = length(pa - ba * h) - r;
                float cov = clamp(0.5 - d, 0.0, 1.0) * fade;
                if (cov <= 0.0) discard;
                float a = vColor.a * cov;
                fragColor = vec4(vColor.rgb * a, a);
            }
        """.trimIndent()
    }
}
