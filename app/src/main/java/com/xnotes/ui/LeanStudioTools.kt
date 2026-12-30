package com.xnotes.ui

import com.xnotes.core.model.LeanFile
import com.xnotes.core.model.LeanProject
import com.xnotes.core.model.LeanStatus
import com.xnotes.core.model.LeanText
import com.xnotes.platform.LeanLspClient

/**
 * The Lean 4 pane operations exposed to the LLM/VLM tool API. The chat path constructs an
 * [EditorLeanToolBridge] over the open note's Editor; a live Math Studio screen passes the same
 * bridge so tools work whether or not the floating studio is currently visible.
 */
internal interface LeanToolBridge {
    fun projects(): List<LeanProject>
    fun activeProject(): LeanProject?
    fun openProject(projectId: String?): LeanProject?
    fun createProject(
        name: String?,
        source: String?,
        fileName: String?,
        toolchain: String?,
        serverUrl: String?,
    ): LeanProject?
    fun setSource(projectId: String?, fileName: String?, source: String, append: Boolean): LeanProject?
    fun addFile(projectId: String?, name: String?, source: String?): LeanProject?
    fun setServer(projectId: String?, serverUrl: String): LeanProject?
    fun check(projectId: String?, fileName: String?): String
    fun placeMarkdown(projectId: String?, fileName: String?): Boolean
    fun placeSnapshot(projectId: String?, fileName: String?, useGoal: Boolean): Boolean
    fun updateBlocks(projectId: String?): Int
    fun closeStudio()
}

internal object LeanToolSelection {
    fun project(projects: List<LeanProject>, id: String?): LeanProject? {
        val key = id?.trim()?.takeIf { it.isNotEmpty() && !it.equals("active", true) && !it.equals("note", true) }
        return if (key != null) projects.firstOrNull { it.id == key || it.name.equals(key, ignoreCase = true) }
        else projects.lastOrNull()
    }

    fun fileIndex(project: LeanProject, fileName: String?): Int {
        val wanted = fileName?.trim()?.trimStart('/')?.takeIf { it.isNotEmpty() }
        val exact = if (wanted == null) -1 else project.files.indexOfFirst { it.name == wanted || it.name.substringAfterLast('/').equals(wanted, ignoreCase = true) }
        return if (exact >= 0) exact else project.activeFile.coerceIn(0, project.files.lastIndex.coerceAtLeast(0))
    }

    fun file(project: LeanProject, fileName: String?): LeanFile = project.files.getOrNull(fileIndex(project, fileName)) ?: project.activeFile()

    fun cleanFileName(raw: String?): String {
        val base = raw?.trim()?.replace('\\', '/')?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "Main.lean"
        val withExt = if (base.endsWith(".lean", ignoreCase = true)) base else "$base.lean"
        return withExt.replace(Regex("[^A-Za-z0-9_.-]"), "_").take(100)
    }
}

/** Editor-backed implementation shared by chat fallback tools and the live Math Studio host. */
internal class EditorLeanToolBridge(private val editor: Editor) : LeanToolBridge {
    private fun all(): List<LeanProject> = editor.state.document.leanProjects
    private fun resolve(projectId: String?): LeanProject? = LeanToolSelection.project(all(), projectId)

    override fun projects(): List<LeanProject> = all().toList()

    override fun activeProject(): LeanProject? =
        editor.leanProject(editor.leanStudioProjectId) ?: all().lastOrNull()

    override fun openProject(projectId: String?): LeanProject? {
        val found = resolve(projectId)
        if (found != null) {
            editor.openLeanStudio(found.id)
            return found
        }
        if (projectId != null && projectId.isNotBlank() && !projectId.equals("active", true) && !projectId.equals("note", true)) {
            return null
        }
        val created = editor.newLeanProject() ?: return null
        editor.openLeanStudio(created.id)
        return created
    }

    override fun createProject(
        name: String?,
        source: String?,
        fileName: String?,
        toolchain: String?,
        serverUrl: String?,
    ): LeanProject? {
        val normalizedServer = serverUrl?.trim().orEmpty()
        if (normalizedServer.isNotEmpty() && runCatching { LeanLspClient.parseEndpoint(normalizedServer) }.isFailure) return null
        val project = editor.newLeanProject(
            name = LeanToolSelection.cleanFileName(fileName ?: name ?: "Untitled.lean"),
            source = source,
            toolchain = toolchain?.takeIf { it.isNotBlank() } ?: LeanProject.DEFAULT_TOOLCHAIN,
        ) ?: return null
        val wantedFile = LeanToolSelection.cleanFileName(fileName ?: project.name)
        if (project.files.isNotEmpty()) {
            // Keep the starter file conventional while carrying a user-requested Main file name.
            val starter = project.files[0]
            starter.name = wantedFile
            if (source != null) {
                editor.saveLeanFileSource(project.id, 0, source)
            } else {
                editor.saveLeanFileSource(project.id, 0, starter.source)
            }
        }
        if (normalizedServer.isNotEmpty()) {
            editor.updateLeanProjectMeta(
                project.id,
                serverUrl = normalizedServer,
                toolchain = toolchain,
                backendMode = com.xnotes.platform.LeanBackend.modeFor(normalizedServer, ""),
            )
        } else if (!toolchain.isNullOrBlank()) {
            editor.updateLeanProjectMeta(project.id, toolchain = toolchain)
        }
        editor.openLeanStudio(project.id)
        return editor.leanProject(project.id)
    }

    override fun setSource(projectId: String?, fileName: String?, source: String, append: Boolean): LeanProject? {
        val project = resolve(projectId) ?: return null
        val idx = LeanToolSelection.fileIndex(project, fileName)
        val file = project.files.getOrNull(idx) ?: return null
        val next = if (append) file.source + source else source
        editor.saveLeanFileSource(project.id, idx, next)
        if (project.activeFile != idx) editor.setLeanActiveFile(project.id, idx)
        return editor.leanProject(project.id)
    }

    override fun addFile(projectId: String?, name: String?, source: String?): LeanProject? {
        val project = resolve(projectId) ?: return null
        val file = editor.addLeanFile(project.id, LeanToolSelection.cleanFileName(name)) ?: return null
        if (source != null) {
            val idx = project.files.indexOfFirst { it === file }
            if (idx >= 0) editor.saveLeanFileSource(project.id, idx, source)
        }
        return editor.leanProject(project.id)
    }

    override fun setServer(projectId: String?, serverUrl: String): LeanProject? {
        val project = resolve(projectId) ?: return null
        val url = com.xnotes.platform.LeanBackend.normalizeEndpoint(serverUrl)
        if (url.isNotEmpty() && runCatching { LeanLspClient.parseEndpoint(url) }.isFailure) return null
        editor.updateLeanProjectMeta(
            project.id,
            serverUrl = url,
            backendMode = if (url.isEmpty()) com.xnotes.platform.LeanBackend.MODE_OFFLINE
            else com.xnotes.platform.LeanBackend.modeFor(url, ""),
        )
        return editor.leanProject(project.id)
    }

    override fun check(projectId: String?, fileName: String?): String {
        val project = resolve(projectId) ?: return LeanStatus.UNCHECKED.id
        val file = LeanToolSelection.file(project, fileName)
        val idx = LeanToolSelection.fileIndex(project, fileName)
        if (project.activeFile != idx) editor.setLeanActiveFile(project.id, idx)
        val local = LeanText.localStatus(file.source, connected = false, hasErrors = false, hasWarnings = false)
        val current = project.leanStatus
        val status = when {
            local == LeanStatus.SORRY -> LeanStatus.SORRY
            current == LeanStatus.VERIFIED || current == LeanStatus.ERROR || current == LeanStatus.SORRY -> current
            else -> local
        }
        editor.updateLeanProjectMeta(project.id, status = status.id)
        // Opening the studio attaches its live LSP client when the project has a configured server.
        if (project.serverUrl.isNotBlank()) editor.openLeanStudio(project.id)
        return status.id
    }

    override fun placeMarkdown(projectId: String?, fileName: String?): Boolean {
        val project = resolve(projectId) ?: return false
        val file = LeanToolSelection.file(project, fileName)
        val markdown = LeanText.toMarkdown(project, file)
        return editor.placeLeanMarkdown(project.id, file.name, markdown)
    }

    override fun placeSnapshot(projectId: String?, fileName: String?, useGoal: Boolean): Boolean {
        val project = resolve(projectId) ?: return false
        val file = LeanToolSelection.file(project, fileName)
        val text = if (useGoal) project.cachedGoal.ifBlank { file.source } else file.source
        val title = if (useGoal) "Goal · ${project.displayTitle()}" else "${project.displayTitle()} · proof"
        return editor.placeLeanSnapshot(project.id, file.name, title, text, if (useGoal) "goal" else "proof")
    }

    override fun updateBlocks(projectId: String?): Int {
        val project = resolve(projectId) ?: return 0
        return editor.updateLeanCanvasBlocks(project.id)
    }

    override fun closeStudio() {
        editor.closeLeanStudio()
    }
}
