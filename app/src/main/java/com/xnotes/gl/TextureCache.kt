package com.xnotes.gl

import android.graphics.Bitmap
import android.opengl.GLES30
import android.opengl.GLUtils
import com.xnotes.core.model.ImageData
import com.xnotes.platform.ImageDecoder
import java.util.IdentityHashMap
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * GL textures for placed images, decoded on demand at the size the current zoom needs.
 *
 * Images keep their encoded bytes on disk and are decoded only when drawn, which is what keeps a
 * canvas full of photographs off the heap. That property has to survive the move to GL, so nothing
 * here holds a full-resolution bitmap: a decode produces a texture at the size the screen can
 * actually show, the bitmap is recycled immediately, and the texture is re-made only when the zoom
 * has moved far enough that the one in hand is visibly coarse.
 *
 * Decoding runs off the render thread, because it reads a file and can take tens of milliseconds.
 * The upload has to happen with the context current, so a finished decode is queued and picked up
 * at the start of the next frame.
 */
class TextureCache(private val budgetBytes: Long = DEFAULT_BUDGET_BYTES) {

    private class Entry(
        val texture: Int,
        val width: Int,
        val height: Int,
        /** Longest edge, in pixels, this texture was decoded for. */
        val decodedFor: Int,
        var lastUsedFrame: Long,
    ) {
        /** Base level plus the generated mip chain (~4/3 of base) charged to the texture budget. */
        val bytes: Long get() = width.toLong() * height * 4L * 4L / 3L
    }

    private class Pending(val image: ImageData, val bitmap: Bitmap, val decodedFor: Int, val token: Long)

    private val entries = IdentityHashMap<ImageData, Entry>()
    private val ready = ConcurrentLinkedQueue<Pending>()
    /** In-flight decode target per image, tag = (contextGen << 32) | targetEdge. */
    private val decoding = IdentityHashMap<ImageData, Long>()

    private var contextGen = -1
    private var frame = 0L
    /** Reused GL name scratch so upload/evict/release paths allocate nothing per texture. */
    private val textureIdScratch = IntArray(1)

    /** Bytes the live textures occupy, for the debug readout. */
    var residentBytes: Long = 0
        private set

    /** Images whose decode has been asked for and not yet arrived. */
    val pendingCount: Int get() = synchronized(decoding) { decoding.size }

    val textureCount: Int get() = entries.size

    /** A new context: every texture name is gone, so drop the lot rather than delete it. */
    fun onContextCreated(gen: Int) {
        contextGen = gen
        entries.clear()
        synchronized(decoding) { decoding.clear() }
        while (true) (ready.poll() ?: break).bitmap.recycle()
        residentBytes = 0
    }

    /** Take in whatever finished decoding since the last frame. Call with the context current. */
    fun uploadPending() {
        while (true) {
            val next = ready.poll() ?: return
            synchronized(decoding) {
                if (decoding[next.image] == next.token) decoding.remove(next.image)
            }
            if (next.bitmap.isRecycled) continue
            val existing = entries.remove(next.image)
            if (existing != null) {
                residentBytes -= existing.bytes
                textureIdScratch[0] = existing.texture
                GLES30.glDeleteTextures(1, textureIdScratch, 0)
            }
            GLES30.glGenTextures(1, textureIdScratch, 0)
            val name = textureIdScratch[0]
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, name)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
            GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, next.bitmap, 0)
            // Placed images are decoded at a power-of-two edge chosen for a zoom step; when the
            // view zooms back out that texture is sampled far below its native size. A mip chain
            // keeps that minified draw clean and lets the sampler read smaller levels instead of
            // thrashing the texture cache with strided full-resolution fetches.
            GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
            val entry = Entry(name, next.bitmap.width, next.bitmap.height, next.decodedFor, frame)
            entries[next.image] = entry
            residentBytes += entry.bytes
            next.bitmap.recycle()
        }
    }

    /**
     * The texture for [image] at a size that suits [wantedLongEdge] device pixels, or 0 when one is
     * not ready yet. Asks for a decode when there is nothing, or when what is held is coarse enough
     * that the difference would show.
     */
    fun textureFor(image: ImageData, wantedLongEdge: Int, decodeOn: (Runnable) -> Unit): Int {
        val target = targetSize(wantedLongEdge)
        val entry = entries[image]
        if (entry != null) {
            entry.lastUsedFrame = frame
            // Re-decode only on a real step up: re-uploading for every small zoom change would
            // spend more time decoding than drawing.
            if (target > entry.decodedFor && entry.decodedFor < maxEdge(image)) request(image, target, decodeOn)
            return entry.texture
        }
        request(image, target, decodeOn)
        return 0
    }

    /** Mark the start of a frame and evict whatever the budget no longer covers. */
    fun beginFrame() {
        frame++
        if (residentBytes <= budgetBytes) return
        // Least recently drawn first: what is off screen goes before what is on it. Textures
        // drawn on the previous frame are protected (the draw hasn't happened yet this frame),
        // so a pair of large visible images isn't evicted and re-decoded every frame. Only a
        // hard over-budget condition forces eviction of recent textures.
        val ordered = entries.entries.sortedBy { it.value.lastUsedFrame }
        val protectFrom = frame - 1
        for ((image, entry) in ordered) {
            if (residentBytes <= budgetBytes) break
            if (entry.lastUsedFrame >= protectFrom) continue
            textureIdScratch[0] = entry.texture
            GLES30.glDeleteTextures(1, textureIdScratch, 0)
            residentBytes -= entry.bytes
            entries.remove(image)
        }
        if (residentBytes > budgetBytes * 2L) {
            for ((image, entry) in ordered) {
                if (residentBytes <= budgetBytes) break
                if (!entries.containsKey(image)) continue
                if (entry.lastUsedFrame >= frame) continue
                textureIdScratch[0] = entry.texture
                GLES30.glDeleteTextures(1, textureIdScratch, 0)
                residentBytes -= entry.bytes
                entries.remove(image)
            }
        }
    }

    /** Drop everything, deleting the textures. Call with the context current. */
    fun release() {
        for (entry in entries.values) {
            textureIdScratch[0] = entry.texture
            GLES30.glDeleteTextures(1, textureIdScratch, 0)
        }
        entries.clear()
        residentBytes = 0
    }

    private fun request(image: ImageData, target: Int, decodeOn: (Runnable) -> Unit) {
        val gen = contextGen
        val token = (gen.toLong() shl 32) or (target.toLong() and 0xffffffffL)
        synchronized(decoding) {
            val already = decoding[image] ?: -1L
            val sameGen = (already ushr 32).toInt() == gen
            val alreadyTarget = (already and 0xffffffffL).toInt()
            if (sameGen && alreadyTarget >= target) return
            decoding[image] = token
        }
        decodeOn(
            Runnable {
                val edge = target.coerceAtMost(maxEdge(image))
                val bitmap = runCatching { ImageDecoder.decodeSampledFile(image.file.path, edge, edge) }.getOrNull()
                if (bitmap == null || gen != contextGen) {
                    bitmap?.recycle()
                    synchronized(decoding) {
                        if (decoding[image] == token) decoding.remove(image)
                    }
                    return@Runnable
                }
                ready.add(Pending(image, bitmap, target, token))
            },
        )
    }

    /**
     * The decode size for a wanted edge, rounded up to a power of two. Rounding is what stops a
     * slow pinch from re-decoding on every frame: the target only changes at doublings.
     */
    private fun targetSize(wantedLongEdge: Int): Int {
        var size = MIN_EDGE
        while (size < wantedLongEdge && size < MAX_EDGE) size *= 2
        return size
    }

    private fun maxEdge(image: ImageData): Int = maxOf(image.width, image.height).coerceAtLeast(1)

    companion object {
        /** Texture memory the cache aims to stay under. */
        const val DEFAULT_BUDGET_BYTES = 96L * 1024 * 1024

        /** Smallest and largest decode edge, in pixels. */
        const val MIN_EDGE = 128
        const val MAX_EDGE = 4096
    }
}
