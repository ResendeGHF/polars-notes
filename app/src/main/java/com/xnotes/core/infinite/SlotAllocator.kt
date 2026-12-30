package com.xnotes.core.infinite

/**
 * A first-fit allocator over a linear array of slots, with adjacent free ranges coalesced so a
 * document that is edited for hours does not fragment its buffers into uselessness.
 *
 * Free ranges live in primitive arrays (sorted by offset) instead of boxed lists: a busy stroke
 * can free and reallocate hundreds of slices per second, and removal/insertion should not churn
 * the heap or pay ArrayList shifts on boxed Ints.
 */
class SlotAllocator(initialCapacity: Int) {

    var capacity: Int = initialCapacity
        private set

    /** Slots handed out and not yet freed. */
    var used: Int = 0
        private set

    private var bump = 0

    /** One past the highest slot handed out; the holes below it are not room for a new run. */
    val end: Int get() = bump

    // Free ranges as (offset, count) pairs, kept sorted by offset so neighbours coalesce.
    private var freeOffsets = IntArray(0)
    private var freeCounts = IntArray(0)
    private var freeSize = 0

    fun allocate(count: Int): Int? {
        if (count <= 0) return null
        if (count > capacity - used) return null
        var i = 0
        while (i < freeSize) {
            val have = freeCounts[i]
            if (have >= count) {
                val offset = freeOffsets[i]
                if (have == count) {
                    removeFreeAt(i)
                } else {
                    freeOffsets[i] = offset + count
                    freeCounts[i] = have - count
                }
                used += count
                return offset
            }
            i++
        }
        if (bump + count > capacity) return null
        val offset = bump
        bump += count
        used += count
        return offset
    }

    fun free(offset: Int, count: Int) {
        if (count <= 0) return
        used -= count
        // A range freed at the very end just rewinds the bump pointer, which is the common case
        // while drawing: the newest stroke is the one most likely to be undone.
        if (offset + count == bump) {
            bump = offset
            reclaimTail()
            return
        }
        var lo = 0
        var hi = freeSize
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (freeOffsets[mid] < offset) lo = mid + 1 else hi = mid
        }
        val at = lo
        ensureFreeCapacity(freeSize + 1)
        if (at < freeSize) {
            System.arraycopy(freeOffsets, at, freeOffsets, at + 1, freeSize - at)
            System.arraycopy(freeCounts, at, freeCounts, at + 1, freeSize - at)
        }
        freeOffsets[at] = offset
        freeCounts[at] = count
        freeSize++
        coalesceAround(at)
    }

    fun reset() {
        bump = 0
        used = 0
        freeSize = 0
    }

    fun grow(newCapacity: Int) {
        if (newCapacity > capacity) capacity = newCapacity
    }

    /** Capacity that fits [count] more slots past [end], doubled from the current, or null past an Int. */
    fun grownCapacity(count: Int): Int? {
        val need = bump.toLong() + count
        var cap = maxOf(capacity, 1).toLong()
        while (cap < need) cap *= 2
        return if (cap > Int.MAX_VALUE) null else cap.toInt()
    }

    /** Capacity for a bulk load of [count] more slots past [end], an eighth over, or null past an Int. */
    fun reservedCapacity(count: Long): Int? {
        val need = bump + count
        val cap = need + need / 8
        return if (cap > Int.MAX_VALUE) null else maxOf(capacity.toLong(), cap).toInt()
    }

    /** Pull any free range that now touches the bump pointer back out of the free list. */
    private fun reclaimTail() {
        while (freeSize > 0) {
            val last = freeSize - 1
            if (freeOffsets[last] + freeCounts[last] != bump) return
            bump = freeOffsets[last]
            freeSize--
        }
    }

    private fun removeFreeAt(i: Int) {
        val tailCount = freeSize - i - 1
        if (tailCount > 0) {
            System.arraycopy(freeOffsets, i + 1, freeOffsets, i, tailCount)
            System.arraycopy(freeCounts, i + 1, freeCounts, i, tailCount)
        }
        freeSize--
    }

    private fun coalesceAround(i: Int) {
        var at = i
        if (at + 1 < freeSize && freeOffsets[at] + freeCounts[at] == freeOffsets[at + 1]) {
            freeCounts[at] += freeCounts[at + 1]
            removeFreeAt(at + 1)
        }
        if (at > 0 && freeOffsets[at - 1] + freeCounts[at - 1] == freeOffsets[at]) {
            freeCounts[at - 1] += freeCounts[at]
            removeFreeAt(at)
            at--
        }
        if (at >= 0 && at < freeSize && freeOffsets[at] + freeCounts[at] == bump) {
            bump = freeOffsets[at]
            removeFreeAt(at)
            reclaimTail()
        }
    }

    private fun ensureFreeCapacity(need: Int) {
        if (need <= freeOffsets.size) return
        var cap = if (freeOffsets.isEmpty()) 4 else freeOffsets.size * 2
        while (cap < need) cap *= 2
        freeOffsets = freeOffsets.copyOf(cap)
        freeCounts = freeCounts.copyOf(cap)
    }
}
