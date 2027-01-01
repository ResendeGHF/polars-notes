package com.xnotes.core.model

import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** One `.lean` source file inside a note's Lean project. */
class LeanFile(
    var name: String = "Main.lean",
    var source: String = "",
)

/** Verification state shown on the canvas anchor and in the studio header. */
enum class LeanStatus(val id: String, val label: String) {
    VERIFIED("verified", "Verified"),
    SORRY("sorry", "sorry"),
    ERROR("error", "Error"),
    UNCHECKED("unchecked", "Unchecked");

    companion object {
        fun fromId(id: String?): LeanStatus = entries.firstOrNull { it.id == id } ?: UNCHECKED
    }
}

/**
 * A Lean 4 project stored inside a note bundle: one or more `.lean` files, the toolchain name and
 * minimal lake metadata, plus an optional user-configured remote Lean LSP WebSocket endpoint. The
 * floating studio edits this model; canvas anchors reference it by [id].
 */
class LeanProject(
    var id: String = UUID.randomUUID().toString(),
    var name: String = "Untitled.lean",
    var files: MutableList<LeanFile> = mutableListOf(LeanFile("Main.lean", LeanTemplates.EXAMPLE)),
    var activeFile: Int = 0,
    var toolchain: String = DEFAULT_TOOLCHAIN,
    /** Remote LSP WebSocket bridge (`wss://...`; `ws://localhost/...` allowed for local forwarding). */
    var serverUrl: String = "",
    var status: String = LeanStatus.UNCHECKED.id,
    var cachedGoal: String = "",
    var updatedAt: Long = 0L,
    /** Backend tier chosen in the studio: on_device (default built-in runtime) or companion. */
    var backendMode: String = "on_device",
) {
    val leanStatus: LeanStatus get() = LeanStatus.fromId(status)

    fun activeFile(): LeanFile = files.getOrNull(activeFile.coerceIn(0, files.lastIndex))
        ?: LeanFile().also { files.add(it); activeFile = files.lastIndex }

    fun displayTitle(): String {
        val theorem = LeanText.theoremName(activeFile().source)
        return theorem?.takeIf { it.isNotBlank() } ?: name.ifBlank { "Untitled.lean" }
    }

    companion object {
        const val DEFAULT_TOOLCHAIN = "leanprover/lean4:v4.37.1"
        const val BACKEND_OFFLINE = "offline"
        const val BACKEND_COMPANION = "companion"
        const val BACKEND_ON_DEVICE = "on_device"
    }
}

object LeanTemplates {
    const val EXAMPLE = """theorem add_zero_example (n : Nat) : n + 0 = n := by
  rfl
"""
    const val NEW_FILE = "-- New Lean 4 file\n"
}

/** Pure Lean helpers shared by the editor, canvas anchor, LSP bridge and export paths. */
object LeanText {
    /** Map of standard LaTeX-style Lean Unicode shortcuts; a trailing space/punctuation triggers expansion. */
    val UNICODE = mapOf(
        "\\to" to "→", "\\rightarrow" to "→", "\\leftarrow" to "←", "\\mapsto" to "↦",
        "\\implies" to "⇒", "\\iff" to "↔", "\\leftrightarrow" to "↔",
        "\\forall" to "∀", "\\exists" to "∃", "\\in" to "∈", "\\notin" to "∉",
        "\\subseteq" to "⊆", "\\subset" to "⊂", "\\supseteq" to "⊇", "\\supset" to "⊃",
        "\\cup" to "∪", "\\cap" to "∩", "\\emptyset" to "∅", "\\union" to "∪", "\\inter" to "∩",
        "\\lambda" to "λ", "\\Lambda" to "Λ", "\\Pi" to "Π", "\\Sigma" to "Σ", "\\Gamma" to "Γ",
        "\\alpha" to "α", "\\beta" to "β", "\\gamma" to "γ", "\\delta" to "δ", "\\epsilon" to "ε",
        "\\theta" to "θ", "\\mu" to "μ", "\\pi" to "π", "\\sigma" to "σ", "\\phi" to "φ",
        "\\omega" to "ω", "\\Omega" to "Ω", "\\Delta" to "Δ",
        "\\le" to "≤", "\\leq" to "≤", "\\ge" to "≥", "\\geq" to "≥", "\\ne" to "≠", "\\neq" to "≠",
        "\\land" to "∧", "\\wedge" to "∧", "\\lor" to "∨", "\\vee" to "∨", "\\neg" to "¬", "\\not" to "¬",
        "\\cdot" to "·", "\\times" to "×", "\\pm" to "±", "\\infty" to "∞", "\\vdash" to "⊢",
        "\\models" to "⊨", "\\top" to "⊤", "\\bot" to "⊥", "\\sum" to "∑", "\\prod" to "∏",
        "\\int" to "∫", "\\partial" to "∂", "\\nabla" to "∇", "\\sqrt" to "√",
        "\\NN" to "ℕ", "\\ZZ" to "ℤ", "\\QQ" to "ℚ", "\\RR" to "ℝ", "\\CC" to "ℂ",
        "\\N" to "ℕ", "\\Z" to "ℤ", "\\Q" to "ℚ", "\\R" to "ℝ", "\\C" to "ℂ",
    )

    /** Common symbol buttons in the studio toolbar. */
    val QUICK_SYMBOLS = listOf("∀", "∃", "→", "↔", "∧", "∨", "¬", "≠", "≤", "≥", "∈", "∉", "⊆", "λ", "ℕ", "ℝ", "⟨", "⟩")

    /**
     * Expand a just-completed `\command` token before [cursor]. A space or punctuation after the
     * command triggers expansion but is preserved; returns null when nothing changed.
     */
    fun expandUnicodeShortcut(text: String, cursor: Int): Pair<String, Int>? {
        if (cursor <= 0 || cursor > text.length) return null
        var end = cursor
        var suffix = 0
        while (end > 0 && text[end - 1].isWhitespace()) { end--; suffix++ }
        if (end == 0) return null
        // Only expand when the command just ended (space/punctuation) or the caret is right after it.
        var start = end
        while (start > 0 && !text[start - 1].isWhitespace() && text[start - 1] != '(' && text[start - 1] != ',' && text[start - 1] != '[') {
            start--
        }
        if (start >= end) return null
        val token = text.substring(start, end)
        val symbol = UNICODE[token] ?: return null
        // Require a delimiter after a short prefix to avoid expanding \to while typing \top.
        if (suffix == 0 && cursor < text.length) {
            val next = text[cursor]
            if (next.isLetterOrDigit()) return null
        }
        if (suffix == 0) {
            // Immediate expansion is allowed for unambiguous complete commands only when the token is long enough.
            if (token.length < 4) return null
        }
        val out = text.replaceRange(start, end, symbol)
        return out to (start + symbol.length + suffix)
    }

    /** Normalize a user/imported Lean file name: basename only, safe characters, `.lean` suffix. */
    fun normalizeFileName(raw: String?, fallback: String = "New.lean"): String {
        val base = raw.orEmpty().trim().replace('\\', '/').substringAfterLast('/').trim()
        val cleaned = base.replace(Regex("[^\\p{L}\\p{N}_.-]"), "_").trim('_', '.').take(96)
        var name = cleaned.ifEmpty { fallback.substringAfterLast('/').ifBlank { "New.lean" } }
        while (name.endsWith(".lean.lean", ignoreCase = true)) name = name.dropLast(5)
        if (!name.endsWith(".lean", ignoreCase = true)) name += ".lean"
        return name.take(100)
    }

    /** Pick a non-colliding `.lean` name in [existing], appending `_2`, `_3`, ... when needed. */
    fun uniqueFileName(desired: String, existing: Collection<String>): String {
        val name = normalizeFileName(desired)
        if (existing.none { it.equals(name, ignoreCase = true) }) return name
        val stem = name.removeSuffix(".lean").removeSuffix(".LEAN")
        var n = 2
        while (existing.any { it.equals("${stem}_$n.lean", ignoreCase = true) }) n++
        return "${stem}_$n.lean"
    }

    /** Clean a project display name; null when blank. */
    fun cleanProjectName(raw: String?): String? =
        raw?.replace(Regex("\\s+"), " ")?.trim()?.take(80)?.takeIf { it.isNotEmpty() }

    /** Offset in [text] for a 0-based LSP (line, UTF-16-ish character) position, clamped safely. */
    fun offsetForLspPosition(text: String, line: Int, character: Int): Int {
        if (text.isEmpty()) return 0
        val targetLine = line.coerceAtLeast(0)
        var current = 0
        var lineStart = 0
        while (current < targetLine && lineStart < text.length) {
            val nl = text.indexOf('\n', lineStart)
            if (nl < 0) return text.length
            lineStart = nl + 1
            current++
        }
        if (lineStart >= text.length) return text.length
        val lineEnd = text.indexOf('\n', lineStart).let { if (it < 0) text.length else it }
        return (lineStart + character.coerceAtLeast(0)).coerceIn(lineStart, lineEnd)
    }

    /**
     * Auto-indent a single Enter keypress: keep the current line's indentation and add two spaces
     * after block openers (`by`, `where`, `do`, `match`, `=>`, ...). Returns null when [after] is
     * not exactly [before] with one newline inserted at the caret.
     */
    fun autoIndentAfterNewline(before: String, after: String, cursorAfter: Int): Pair<String, Int>? {
        if (cursorAfter <= 0 || cursorAfter > after.length) return null
        if (after.length != before.length + 1) return null
        val at = cursorAfter - 1
        if (after[at] != '\n') return null
        if (at > before.length) return null
        if (after.substring(0, at) != before.substring(0, at)) return null
        if (after.substring(at + 1) != before.substring(at)) return null
        val lineStart = before.lastIndexOf('\n', at - 1) + 1
        val prefix = before.substring(lineStart, at)
        val indent = prefix.takeWhile { it == ' ' || it == '\t' }
        val trimmed = prefix.trimEnd()
        val extra = if (
            trimmed.endsWith("=>") ||
            Regex("(^|\\s)(by|where|do|then|else|match|with|calc)$").containsMatchIn(trimmed)
        ) "  " else ""
        val insertion = "\n" + indent + extra
        val result = before.replaceRange(at, at, insertion)
        return result to (at + insertion.length)
    }

    fun theoremName(source: String): String? {
        val m = Regex("(?m)^\\s*(?:theorem|lemma|def|abbrev|example)\\s+([A-Za-z_\\p{L}][\\w'\\p{L}]*)").find(source)
        return m?.groupValues?.getOrNull(1)
    }

    /** Cursor offset → LSP (line, UTF-16 character) position. */
    fun lspPosition(text: String, offset: Int): Pair<Int, Int> {
        val at = offset.coerceIn(0, text.length)
        var line = 0
        var lineStart = 0
        var i = 0
        while (i < at) {
            if (text[i] == '\n') { line++; lineStart = i + 1 }
            i++
        }
        return line to (at - lineStart)
    }

    /** Source with comments and string literals blanked, so keyword checks do not match prose. */
    fun codeOnly(source: String): String {
        val spans = LeanSyntax.spans(source).filter {
            it.kind == LeanTokenKind.COMMENT || it.kind == LeanTokenKind.STRING
        }
        if (spans.isEmpty()) return source
        val sb = StringBuilder(source.length)
        var at = 0
        for (s in spans) {
            if (s.start > at) sb.append(source, at, s.start.coerceAtMost(source.length))
            if (s.end > s.start) sb.append(' ')
            at = maxOf(at, s.end.coerceAtMost(source.length))
        }
        if (at < source.length) sb.append(source, at, source.length)
        return sb.toString()
    }

    fun hasSorryOrAdmit(source: String): Boolean =
        Regex("\\b(sorry|admit)\\b").containsMatchIn(codeOnly(source))

    /** A custom `axiom` / `constant` declaration makes a file unverified even when the kernel accepts it. */
    fun hasCustomAxiom(source: String): Boolean =
        Regex("(?m)^\\s*(?:(?:private|protected|noncomputable|unsafe)\\s+)*(?:axiom|constant)\\b")
            .containsMatchIn(codeOnly(source))

    /** Local status: Verified requires a completed check, a theorem/lemma/example/def, and no sorry/admit/custom axiom. */
    fun localStatus(
        source: String,
        connected: Boolean,
        hasErrors: Boolean,
        hasWarnings: Boolean,
        hasAxiom: Boolean = hasCustomAxiom(source),
    ): LeanStatus {
        if (hasErrors) return LeanStatus.ERROR
        if (hasSorryOrAdmit(source) || hasAxiom) return LeanStatus.SORRY
        if (!connected) return LeanStatus.UNCHECKED
        if (Regex("\\b(theorem|lemma|example|def|abbrev)\\b").containsMatchIn(codeOnly(source))) {
            return LeanStatus.VERIFIED
        }
        return LeanStatus.UNCHECKED
    }

    /**
     * Markdown + LaTeX representation of a Lean file for insertion onto the canvas: a heading with
     * the theorem/definition name, a display equation derived from its statement, and a fenced Lean
     * code block.
     */
    fun toMarkdown(project: LeanProject, file: LeanFile = project.activeFile()): String {
        val source = file.source.trim()
        val title = theoremName(source) ?: project.name.substringBeforeLast('.').ifBlank { "Lean 4" }
        val statement = theoremStatement(source)
        val sb = StringBuilder()
        sb.append("### ").append(title).append("\n\n")
        if (!statement.isNullOrBlank()) {
            sb.append("$$\n").append(leanToLatex(statement)).append("\n$$\n\n")
        }
        sb.append("```lean\n").append(source.take(20000)).append("\n```\n")
        return sb.toString()
    }

    private fun theoremStatement(source: String): String? {
        val lines = source.lines()
        val start = lines.indexOfFirst { Regex("^\\s*(theorem|lemma|def|example)\\b").containsMatchIn(it) }
        if (start < 0) return null
        val out = StringBuilder()
        var depth = 0
        var i = start
        while (i < lines.size && i < start + 40) {
            val line = lines[i]
            if (i > start && line.isNotBlank() && !line.first().isWhitespace() && depth <= 0) break
            out.append(line.trim()).append(' ')
            depth += line.count { it == '(' || it == '{' || it == '[' } - line.count { it == ')' || it == '}' || it == ']' }
            if (i == start && line.contains(":=")) break
            if (line.trim().endsWith(":=") || line.trim().endsWith("by")) break
            i++
        }
        val text = out.toString().substringBefore(":=").trim()
        return text.ifBlank { null }
    }

    /** Approximate Lean statement → LaTeX for the canvas equation block. */
    fun leanToLatex(lean: String): String {
        // Wrap identifiers first so TeX commands inserted by symbol replacement are not wrapped.
        var s = Regex("\\b([A-Za-z_][A-Za-z0-9_']*)\\b").replace(lean) { "\\mathrm{${it.value}}" }
        val replacements = listOf(
            "ℕ" to "\\mathbb{N}", "ℤ" to "\\mathbb{Z}", "ℚ" to "\\mathbb{Q}", "ℝ" to "\\mathbb{R}", "ℂ" to "\\mathbb{C}",
            "∀" to "\\forall ", "∃" to "\\exists ", "→" to "\\to ", "←" to "\\leftarrow ", "↔" to "\\leftrightarrow ",
            "⇒" to "\\Rightarrow ", "≤" to "\\le ", "≥" to "\\ge ", "≠" to "\\ne ", "∈" to "\\in ", "∉" to "\\notin ",
            "⊆" to "\\subseteq ", "∪" to "\\cup ", "∩" to "\\cap ", "∅" to "\\emptyset ", "∧" to "\\land ", "∨" to "\\lor ",
            "¬" to "\\neg ", "λ" to "\\lambda ", "π" to "\\pi ", "α" to "\\alpha ", "β" to "\\beta ", "·" to "\\cdot ",
            "×" to "\\times ", "∞" to "\\infty ", "⊢" to "\\vdash ", "∑" to "\\sum ", "∏" to "\\prod ", "∫" to "\\int ",
        )
        for ((k, v) in replacements) s = s.replace(k, v)
        return s.replace(Regex("\\s+"), " ").trim()
    }

    /** Minimal standalone lake project ZIP containing every `.lean` file, `lakefile.lean` and `lean-toolchain`. */
    fun exportProjectZip(project: LeanProject): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            val safeName = project.name.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9_.-]"), "_").ifBlank { "lean_project" }
            for (f in project.files) {
                val entry = f.name.replace('\\', '/').trimStart('/').ifEmpty { "Main.lean" }
                zos.putNextEntry(ZipEntry(entry))
                zos.write(f.source.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            val roots = project.files.joinToString(", ") { f ->
                val base = f.name.substringAfterLast('/').substringBeforeLast('.').replace(Regex("[^A-Za-z0-9_]"), "_").ifBlank { "Main" }
                "`" + base
            }
            val libName = safeName.replace(Regex("[^A-Za-z0-9_]"), "_").let { if (it.firstOrNull()?.isDigit() == true) "_$it" else it }
            val lakefile = """
                import Lake
                open Lake DSL

                package «$safeName» where
                  leanOptions := #[⟨`autoImplicit, false⟩]

                @[default_target]
                lean_lib «$libName» where
                  roots := #[$roots]
            """.trimIndent() + "\n"
            zos.putNextEntry(ZipEntry("lakefile.lean"))
            zos.write(lakefile.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("lean-toolchain"))
            zos.write((project.toolchain.ifBlank { LeanProject.DEFAULT_TOOLCHAIN } + "\n").toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        return out.toByteArray()
    }
}

/** Syntax token categories for Lean 4 highlighting. */
enum class LeanTokenKind { KEYWORD, TACTIC, COMMENT, STRING, NUMBER, OPERATOR }

data class LeanSpan(val start: Int, val end: Int, val kind: LeanTokenKind)

/** Small, allocation-light Lean 4 tokenizer used by the editor’s visual highlighting. */
object LeanSyntax {
    private val KEYWORDS = setOf(
        "import", "open", "namespace", "section", "end", "variable", "universe", "theorem", "lemma",
        "def", "abbrev", "example", "axiom", "inductive", "structure", "class", "instance", "where",
        "fun", "let", "have", "show", "from", "at", "by", "with", "match", "if", "then", "else",
        "do", "calc", "mutual", "private", "protected", "noncomputable", "partial", "unsafe", "deriving",
        "extends", "forall", "exists", "in", "return", "termination_by", "decreasing_by", "set_option",
    )
    private val TACTICS = setOf(
        "intro", "intros", "apply", "exact", "rfl", "simp", "simpa", "rw", "rewrite", "unfold",
        "induction", "cases", "constructor", "left", "right", "use", "exists", "obtain", "refine",
        "assumption", "contradiction", "omega", "linarith", "nlinarith", "ring", "field_simp",
        "norm_num", "aesop", "tauto", "ext", "funext", "fin_cases", "decide", "trivial", "specialize",
        "revert", "generalize", "clear", "rename", "subst", "split", "split_ifs", "by_cases",
        "by_contra", "push_neg", "positivity", "gcongr", "conv", "change", "have", "show", "calc",
        "sorry", "admit",
    )

    fun spans(source: String): List<LeanSpan> {
        val out = ArrayList<LeanSpan>()
        var i = 0
        val n = source.length
        while (i < n) {
            val c = source[i]
            if (c == '-' && i + 1 < n && source[i + 1] == '-') {
                val start = i
                while (i < n && source[i] != '\n') i++
                out.add(LeanSpan(start, i, LeanTokenKind.COMMENT))
                continue
            }
            if (c == '/' && i + 1 < n && source[i + 1] == '/') {
                val start = i
                while (i < n && source[i] != '\n') i++
                out.add(LeanSpan(start, i, LeanTokenKind.COMMENT))
                continue
            }
            if (c == '/' && i + 1 < n && source[i + 1] == '*') {
                val start = i
                var depth = 1
                i += 2
                while (i < n && depth > 0) {
                    if (i + 1 < n && source[i] == '/' && source[i + 1] == '*') { depth++; i += 2 }
                    else if (i + 1 < n && source[i] == '*' && source[i + 1] == '/') { depth--; i += 2 }
                    else i++
                }
                out.add(LeanSpan(start, i, LeanTokenKind.COMMENT))
                continue
            }
            if (c == '"') {
                val start = i
                i++
                while (i < n && source[i] != '"') {
                    if (source[i] == '\\' && i + 1 < n) i += 2 else i++
                }
                if (i < n) i++
                out.add(LeanSpan(start, i, LeanTokenKind.STRING))
                continue
            }
            if (c.isLetter() || c == '_') {
                val start = i
                i++
                while (i < n && (source[i].isLetterOrDigit() || source[i] == '_' || source[i] == '\'')) i++
                val word = source.substring(start, i)
                if (word in KEYWORDS) out.add(LeanSpan(start, i, LeanTokenKind.KEYWORD))
                else if (word in TACTICS) out.add(LeanSpan(start, i, LeanTokenKind.TACTIC))
                continue
            }
            if (c.isDigit()) {
                val start = i
                i++
                while (i < n && (source[i].isLetterOrDigit() || source[i] == '.' || source[i] == '_')) i++
                out.add(LeanSpan(start, i, LeanTokenKind.NUMBER))
                continue
            }
            if ("→←↔∀∃∈∉⊆⊂⊇⊃∪∩∧∨¬≠≤≥λΠΣ·×±∞⊢⊨".indexOf(c) >= 0) {
                val start = i
                i++
                out.add(LeanSpan(start, i, LeanTokenKind.OPERATOR))
                continue
            }
            i++
        }
        return out
    }
}
