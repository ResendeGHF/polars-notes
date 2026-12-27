package com.xnotes.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.core.text.HighlightSpan
import com.xnotes.core.text.HighlightTheme
import com.xnotes.platform.TreeSitterHighlighter
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A fenced assistant code block rendered as a native card: language indicator, tree-sitter
 * syntax colours and a button that copies only this block's source.
 */
@Composable
internal fun ChatCodeBlock(
    language: String,
    code: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 12.sp,
    lineHeight: TextUnit = 18.sp,
) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val clipboard = remember(context) { context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager }
    val theme = remember(palette.isDark) { if (palette.isDark) HighlightTheme.DARK else HighlightTheme.LIGHT }
    val highlighter = remember(context) { TreeSitterHighlighter(context) }
    var spans by remember(code, language) { mutableStateOf<List<HighlightSpan>?>(null) }
    LaunchedEffect(code, language) {
        spans = withContext(Dispatchers.Default) {
            val lang = codeLanguage(language)
            runCatching {
                if (highlighter.supports(lang)) highlighter.highlight(code, lang) else fallbackCodeSpans(code)
            }.getOrNull()
        }
    }
    val text = remember(code, spans, theme, palette.text) {
        val base = palette.text.toComposeColor()
        buildAnnotatedString {
            append(code)
            for (span in spans.orEmpty().sortedWith(compareBy<HighlightSpan> { it.start }.thenBy { it.end })) {
                val color = theme.colorFor(span.capture)?.toComposeColor() ?: continue
                val start = span.start.coerceIn(0, code.length)
                val end = span.end.coerceIn(start, code.length)
                if (end > start) addStyle(SpanStyle(color = color), start, end)
            }
        }
    }
    val shape = MaterialTheme.shapes.medium
    Column(
        modifier.fillMaxWidth().clip(shape)
            .background(panelColors().well)
            .border(1.dp, palette.border.toComposeColor(), shape),
    ) {
        Row(
            Modifier.fillMaxWidth().background(panelColors().card).padding(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                language.ifBlank { "text" }.uppercase(),
                color = palette.textDim.toComposeColor(),
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            val copyLabel = stringResource(R.string.copy)
            Row(
                Modifier.clip(CircleShape).clickable(role = Role.Button) {
                    runCatching {
                        clipboard?.setPrimaryClip(ClipData.newPlainText(language.ifBlank { "code" }, code))
                        Toast.makeText(context, context.getString(R.string.copied), Toast.LENGTH_SHORT).show()
                    }
                }.padding(horizontal = 7.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(XnotesIcons.copy, copyLabel, tint = palette.accent.toComposeColor(), modifier = Modifier.size(13.dp))
                Text(copyLabel, color = palette.text.toComposeColor(), fontSize = 10.sp, fontWeight = FontWeight.Medium)
            }
        }
        SelectionContainer {
            Box(Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                Text(
                    text,
                    color = palette.text.toComposeColor(),
                    fontSize = fontSize,
                    lineHeight = lineHeight,
                    fontFamily = FontFamily.Monospace,
                    softWrap = false,
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }
        }
    }
}

private fun codeLanguage(raw: String): String = when (raw.trim().lowercase()) {
    "py" -> "python"
    "js", "jsx" -> "javascript"
    "ts", "tsx" -> "typescript"
    "sh", "shell", "zsh" -> "bash"
    "c++", "cc", "cxx" -> "cpp"
    "rs" -> "rust"
    "kt", "kts" -> "kotlin"
    "yml" -> "yaml"
    "golang" -> "go"
    else -> raw.trim().lowercase()
}

/** Lightweight colouring for languages without a bundled tree-sitter grammar. */
private fun fallbackCodeSpans(code: String): List<HighlightSpan> {
    val out = ArrayList<HighlightSpan>()
    val keywords = Regex("\\b(?:def|class|import|from|return|if|else|elif|for|while|in|try|except|finally|with|as|and|or|not|is|None|True|False|let|var|val|fun|function|const|public|private|static|void|int|float|double|new|struct|type|interface|select|from|where|insert|update|delete|create|table|DROP|JOIN|on|group|order|by|limit)\\b")
    val strings = Regex("\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'")
    val numbers = Regex("\\b(?:0x[0-9A-Fa-f]+|\\d+(?:\\.\\d+)?(?:[eE][+-]?\\d+)?)\\b")
    val comments = Regex("(?m)(?:#|//|--).*$")
    fun add(regex: Regex, capture: String) {
        for (m in regex.findAll(code)) if (m.range.last >= m.range.first) out += HighlightSpan(m.range.first, m.range.last + 1, capture)
    }
    add(comments, "comment")
    add(strings, "string")
    add(numbers, "number")
    add(keywords, "keyword")
    return out
}
