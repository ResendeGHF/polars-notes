package com.xnotes.platform

import java.io.File

data class LeanProcessTreeMemory(
    val processes: Int,
    val pssBytes: Long,
    val anonBytes: Long,
    val rssBytes: Long,
)

/** Reads PSS/anonymous RSS for a native process tree from procfs (same-UID app processes only). */
object LeanProcessMemory {
    /** Fallback when the Process object does not expose its pid: direct child of this service. */
    fun findChildProcess(nameHint: String, parentPid: Long = android.os.Process.myPid().toLong()): Long {
        val entries = File("/proc").listFiles() ?: return -1L
        for (entry in entries) {
            val pid = entry.name.toLongOrNull() ?: continue
            if (!entry.isDirectory) continue
            if (readPpid(pid) != parentPid) continue
            val cmdline = runCatching { File("/proc/$pid/cmdline").readText() }.getOrDefault("")
            if (cmdline.contains(nameHint)) return pid
        }
        return -1L
    }

    fun readTree(rootPid: Long): LeanProcessTreeMemory {
        if (rootPid <= 0L) return LeanProcessTreeMemory(0, 0, 0, 0)
        val pids = treePids(rootPid)
        var pss = 0L
        var anon = 0L
        var rss = 0L
        var count = 0
        for (pid in pids) {
            val sample = readPid(pid) ?: continue
            pss += sample.first
            anon += sample.second
            rss += sample.third
            count++
        }
        return LeanProcessTreeMemory(count, pss, anon, rss)
    }

    private fun treePids(rootPid: Long): List<Long> {
        val processes = File("/proc").listFiles() ?: return listOf(rootPid)
        val children = HashMap<Long, MutableList<Long>>()
        for (entry in processes) {
            val pid = entry.name.toLongOrNull() ?: continue
            if (!entry.isDirectory) continue
            val ppid = readPpid(pid) ?: continue
            children.getOrPut(ppid) { ArrayList() }.add(pid)
        }
        val out = ArrayList<Long>()
        val queue = ArrayDeque<Long>()
        queue.add(rootPid)
        val seen = HashSet<Long>()
        while (queue.isNotEmpty()) {
            val pid = queue.removeFirst()
            if (!seen.add(pid)) continue
            out.add(pid)
            children[pid]?.let { queue.addAll(it) }
        }
        return out
    }

    private fun readPpid(pid: Long): Long? = runCatching {
        val text = File("/proc/$pid/stat").readText()
        val close = text.lastIndexOf(')')
        if (close < 0) return@runCatching null
        val fields = text.substring(close + 2).trim().split(' ')
        // fields[0] = state, fields[1] = ppid (field 4 in proc(5))
        fields.getOrNull(1)?.toLongOrNull()
    }.getOrNull()

    /** Returns (pssBytes, anonBytes, rssBytes), preferring smaps_rollup over statm RSS. */
    private fun readPid(pid: Long): Triple<Long, Long, Long>? {
        val rollup = runCatching { File("/proc/$pid/smaps_rollup").readLines() }.getOrNull()
        if (rollup != null) {
            var pss = -1L
            var anon = 0L
            var rss = -1L
            for (line in rollup) {
                val kb = line.substringAfter(':', "").trim().substringBefore(' ').toLongOrNull() ?: continue
                when {
                    line.startsWith("Pss:") -> pss = kb * 1024L
                    line.startsWith("Pss_Anon:") -> anon = kb * 1024L
                    line.startsWith("Rss:") -> rss = kb * 1024L
                }
            }
            if (pss >= 0L) return Triple(pss, anon, if (rss >= 0L) rss else pss)
        }
        val statm = runCatching { File("/proc/$pid/statm").readText().trim().split(' ') }.getOrNull() ?: return null
        val rssPages = statm.getOrNull(1)?.toLongOrNull() ?: return null
        val page = 4096L
        val rss = rssPages * page
        return Triple(rss, rss, rss)
    }
}
