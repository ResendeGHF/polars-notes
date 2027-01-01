package com.xnotes.core.history

import com.xnotes.core.model.CanvasItem
import com.xnotes.core.model.Document
import com.xnotes.core.model.LeanProject
import com.xnotes.core.model.Page

/** Delete a Lean project and its canvas anchor cards as one undoable step. */
class DeleteLeanProject(
    private val doc: Document,
    private val project: LeanProject,
    private val index: Int,
    private val anchors: List<Pair<Page, CanvasItem>>,
) : Command {
    override fun redo() {
        for ((page, item) in anchors) page.items.removeIdentity(item)
        doc.leanProjects.remove(project)
    }

    override fun undo() {
        if (doc.leanProjects.none { it === project }) {
            doc.leanProjects.add(index.coerceIn(0, doc.leanProjects.size), project)
        }
        for ((page, item) in anchors) if (!page.items.containsIdentity(item)) page.items.add(item)
    }

    override fun touched(locate: (CanvasItem) -> Page?): List<Pair<Page, CanvasItem>> = anchors
}

private fun <T> MutableList<T>.removeIdentity(target: T): Boolean {
    val i = indexOfFirst { it === target }
    if (i < 0) return false
    removeAt(i)
    return true
}

private fun <T> List<T>.containsIdentity(target: T): Boolean = any { it === target }

/** Delete a Lean project and its icon items from an infinite canvas as one undoable step. */
class DeleteLeanProjectOnCanvas(
    private val doc: com.xnotes.core.infinite.InfiniteDocument,
    private val project: LeanProject,
    private val index: Int,
    private val anchors: List<Pair<Int, CanvasItem>>,
) : Command {
    override fun redo() {
        for ((_, item) in anchors) doc.remove(item)
        doc.leanProjects.remove(project)
    }

    override fun undo() {
        if (doc.leanProjects.none { it === project }) {
            doc.leanProjects.add(index.coerceIn(0, doc.leanProjects.size), project)
        }
        for ((slot, item) in anchors.sortedBy { it.first }) {
            if (!doc.holds(item)) doc.add(slot, item)
        }
    }
}
