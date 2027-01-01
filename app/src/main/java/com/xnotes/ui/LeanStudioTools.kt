package com.xnotes.ui

import com.xnotes.core.model.LeanAnchorItem
import com.xnotes.core.model.LeanFile
import com.xnotes.core.model.LeanProject
import com.xnotes.core.model.LeanStatus
import com.xnotes.core.model.LeanTemplates
import com.xnotes.core.model.LeanText
import com.xnotes.core.model.Rgba
import com.xnotes.platform.LeanBackend
import com.xnotes.platform.LeanLspClient
import org.json.JSONObject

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
        color: Rgba = LeanAnchorItem.DEFAULT_COLOR,
        openStudio: Boolean = true,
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

    fun cleanFileName(raw: String?): String =
        LeanText.normalizeFileName(raw, "Main.lean")
}

/** Pure helpers for the LLM-facing Lean 4 proof-project creation API. */
internal object LeanProofTool {
    const val MAX_SOURCE_CHARS = 200_000
    const val DEFAULT_TITLE = "Untitled Proof"

    private val COLOR_NAMES = mapOf(
        "blue" to 0,
        "green" to 1,
        "purple" to 2, "violet" to 2,
        "teal" to 3, "cyan" to 3,
        "red" to 4,
        "amber" to 5, "yellow" to 5, "gold" to 5,
        "orange" to 6,
    )

    /** Clean display title: prefer the requested title, then the Lean theorem name, then a fallback. */
    fun title(rawTitle: String?, source: String?): String {
        val requested = rawTitle?.let { LeanText.cleanProjectName(it) }?.let { title ->
            if (title.endsWith(".lean", ignoreCase = true) && title.length > 5) {
                LeanText.cleanProjectName(title.dropLast(5)) ?: title
            } else title
        }
        val theorem = source?.let { LeanText.theoremName(it) }?.let { LeanText.cleanProjectName(it) }
        return requested ?: theorem ?: DEFAULT_TITLE
    }

    /** Strip a wrapping Markdown ```lean code fence if a model sent one, leaving plain source. */
    fun normalizeSource(raw: String): String {
        val lines = raw.trim().lines()
        if (lines.size >= 2 && lines.first().trim().startsWith("```") && lines.last().trim() == "```") {
            return lines.subList(1, lines.size - 1).joinToString("\n") + "\n"
        }
        return raw
    }

    /** Entry .lean file name; explicit file wins, else the theorem name / title sanitized with .lean. */
    fun fileName(rawFile: String?, title: String, source: String?): String {
        val theorem = source?.let { LeanText.theoremName(it) }?.takeIf { it.isNotBlank() }
        val base = rawFile?.trim()?.takeIf { it.isNotEmpty() } ?: theorem ?: title
        return LeanText.normalizeFileName(base, "Main.lean")
    }

    /** Parse a palette colour name/index/hex; fall back to a rotating palette colour by project count. */
    fun color(raw: Any?, existingCount: Int = 0): Rgba {
        val parsed = when (raw) {
            is Number -> LeanAnchorItem.PALETTE.getOrNull(raw.toInt())
            is String -> {
                val text = raw.trim().lowercase()
                if (text.isEmpty()) null else {
                    text.toIntOrNull()?.let { LeanAnchorItem.PALETTE.getOrNull(it) }
                        ?: COLOR_NAMES[text]?.let { LeanAnchorItem.PALETTE.getOrNull(it) }
                        ?: run {
                            val hex = if (text.startsWith("#")) text else "#$text"
                            LeanAnchorItem.PALETTE.firstOrNull { Rgba.toHex(it).equals(hex, ignoreCase = true) }
                        }
                }
            }
            else -> null
        }
        return parsed ?: LeanAnchorItem.PALETTE[
            existingCount.coerceAtLeast(0) % LeanAnchorItem.PALETTE.size
        ]
    }

    fun color(args: JSONObject, existingCount: Int = 0): Rgba =
        color(if (args.has("color") && !args.isNull("color")) args.opt("color") else null, existingCount)

    /** Human-readable warning included in creation tool results about verification truthfulness. */
    fun verificationNote(openStudio: Boolean): String =
        "The coloured Lean 4 Studio icon, project and .lean file were created on the active note/canvas. " +
            (if (openStudio) {
                "The floating studio is open; the bundled offline Core/Std runtime checks the file and updates the icon and Infoview when available."
            } else {
                "Open it with math_lean_open_project or math_lean_check to check it."
            }) +
            " Do not claim the proof is verified unless the project status becomes verified."
}

/** Editor-backed implementation shared by chat fallback tools and the live Math Studio host. */
internal class EditorLeanToolBridge(private val editor: Editor) : LeanToolBridge {
    private fun all(): List<LeanProject> = editor.leanProjects()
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
        color: Rgba,
        openStudio: Boolean,
    ): LeanProject? {
        val normalizedServer = serverUrl?.trim().orEmpty()
        if (normalizedServer.isNotEmpty() && runCatching { LeanLspClient.parseEndpoint(normalizedServer) }.isFailure) return null
        val cleanSource = source?.take(LeanProofTool.MAX_SOURCE_CHARS)
        val title = LeanProofTool.title(name, cleanSource)
        val entryFile = LeanProofTool.fileName(fileName, title, cleanSource)
        val project = editor.newLeanProject(
            name = title,
            source = cleanSource,
            toolchain = toolchain?.takeIf { it.isNotBlank() } ?: LeanProject.DEFAULT_TOOLCHAIN,
            color = color,
        ) ?: return null
        val starter = project.files.firstOrNull()
        if (starter != null) {
            starter.name = entryFile
            if (cleanSource != null) starter.source = cleanSource
            else if (starter.source.isBlank()) starter.source = LeanTemplates.EXAMPLE
        }
        val local = LeanText.localStatus(starter?.source.orEmpty(), connected = false, hasErrors = false, hasWarnings = false)
        val status = if (local == LeanStatus.SORRY) LeanStatus.SORRY.id else LeanStatus.UNCHECKED.id
        editor.updateLeanProjectMeta(
            project.id,
            toolchain = toolchain?.takeIf { it.isNotBlank() },
            status = status,
            serverUrl = normalizedServer,
            backendMode = if (normalizedServer.isNotEmpty()) LeanBackend.modeFor(normalizedServer, "") else null,
        )
        if (openStudio) editor.openLeanStudio(project.id)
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
            backendMode = if (url.isEmpty()) com.xnotes.platform.LeanBackend.MODE_ON_DEVICE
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
