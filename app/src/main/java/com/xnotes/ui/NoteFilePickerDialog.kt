package com.xnotes.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.core.util.DocumentKind
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Pick a note from the app's own storage as a link target: folder navigation
 * with breadcrumbs, search within the folder, and note rows to tap. Only `.pnote`
 * files are offered (links point at note pages); the note the link is created
 * from is left out via [excludeUri].
 */
@Composable
fun NoteFilePickerDialog(
    editor: Editor,
    excludeUri: String? = null,
    paintOnly: Boolean = false,
    allowCanvas: Boolean = false,
    onCreate: (() -> Unit)? = null,
    onPick: (uri: String, name: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalPalette.current
    val root = editor.browseRoot
    var trail by remember(root) { mutableStateOf(listOf<String>()) } // folder docIds below the root
    var query by remember { mutableStateOf("") }
    var refreshTick by remember { mutableStateOf(0) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (paintOnly) R.string.paint_pick_title else R.string.note_link_pick_title)) },
        text = {
            Column {
            if (onCreate != null) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                        .clickable { onCreate() }
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(XnotesIcons.plus, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.paint_create_new),
                            color = palette.text.toComposeColor(),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            stringResource(R.string.paint_create_new_hint),
                            color = palette.textDim.toComposeColor(),
                            fontSize = 12.sp,
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
            if (root == null) {
                Text(
                    stringResource(if (paintOnly) R.string.pick_notes_folder_first else R.string.graph_no_folder),
                    color = palette.textDim.toComposeColor(),
                )
            } else {
                val currentId = trail.lastOrNull()
                val children by produceState<List<BrowseEntry>?>(null, root, currentId, refreshTick, paintOnly) {
                    value = withContext(Dispatchers.IO) {
                        runCatching {
                            val parent = currentId ?: editor.browseRootDocId(root)
                            val all = editor.browseChildren(root, parent)
                            if (!paintOnly) all
                            else all.filter { e ->
                                e.isDir || (!e.cloud && DocumentKind.ofName(e.name) == DocumentKind.CANVAS &&
                                    editor.looksLikePaintDocument(e.documentUri))
                            }
                        }.getOrNull()
                    }
                }
                Column {
                    // Breadcrumbs: root plus each descended folder.
                    val crumbNames by produceState<List<String>?>(null, root, trail) {
                        value = withContext(Dispatchers.IO) {
                            runCatching {
                                // Names resolve through the same listing the explorer shows.
                                val names = ArrayList<String>()
                                var parent = editor.browseRootDocId(root)
                                for (id in trail) {
                                    val entry = editor.browseChildren(root, parent).firstOrNull {
                                        runCatching { editor.browseDocId(it.documentUri) }.getOrNull() == id
                                    }
                                    names.add(entry?.name ?: "…")
                                    parent = id
                                }
                                names.toList()
                            }.getOrNull()
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = { trail = emptyList(); query = "" }) {
                            Text(stringResource(R.string.note_link_pick_root), fontWeight = if (trail.isEmpty()) FontWeight.Bold else FontWeight.Normal)
                        }
                        val names = crumbNames.orEmpty()
                        for ((i, id) in trail.withIndex()) {
                            Text("›", color = palette.textDim.toComposeColor())
                            TextButton(onClick = { trail = trail.take(i + 1); query = "" }) {
                                Text(
                                    names.getOrElse(i) { "…" }, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    fontWeight = if (i == trail.lastIndex) FontWeight.Bold else FontWeight.Normal,
                                )
                            }
                        }
                    }
                    ExplorerSearchField(query, { query = it }, expandedWidth = 320.dp)
                    Spacer(Modifier.height(4.dp))
                    when (val list = children) {
                        null -> Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                        else -> {
                            val q = query.trim().lowercase()
                            val folders = list.filter { it.isDir && (q.isEmpty() || it.name.lowercase().contains(q)) }
                                .sortedBy { it.name.lowercase() }
                            val notes = list.filter {
                                val kind = DocumentKind.ofName(it.name)
                                val rightKind = if (paintOnly) {
                                    kind == DocumentKind.CANVAS
                                } else if (allowCanvas) {
                                    (kind == DocumentKind.NOTE || kind == DocumentKind.CANVAS) && it.documentUri != excludeUri
                                } else {
                                    kind == DocumentKind.NOTE && it.documentUri != excludeUri
                                }
                                !it.isDir && rightKind &&
                                    (q.isEmpty() || DocumentKind.stripSuffix(it.name).lowercase().contains(q))
                            }.sortedBy { DocumentKind.stripSuffix(it.name).lowercase() }
                            if (folders.isEmpty() && notes.isEmpty()) {
                                Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                                    Text(
                                        stringResource(if (paintOnly) R.string.paint_pick_empty else R.string.note_link_pick_empty),
                                        color = palette.textDim.toComposeColor(),
                                    )
                                }
                            } else {
                                LazyColumn(Modifier.fillMaxWidth().height(280.dp)) {
                                    items(folders, key = { it.documentUri }) { e ->
                                        Row(
                                            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                                .clickable { trail = trail + runCatching { editor.browseDocId(e.documentUri) }.getOrDefault("") ; query = "" }
                                                .padding(horizontal = 8.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(XnotesIcons.folder, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(20.dp))
                                            Spacer(Modifier.width(10.dp))
                                            Text(e.name, color = palette.text.toComposeColor(), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                            Icon(XnotesIcons.next, null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(18.dp))
                                        }
                                    }
                                    items(notes, key = { it.documentUri }) { e ->
                                        val stem = DocumentKind.stripSuffix(e.name)
                                        Row(
                                            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                                .clickable { onPick(e.documentUri, stem) }
                                                .padding(horizontal = 8.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                when {
                                                    paintOnly -> XnotesIcons.brush
                                                    DocumentKind.ofName(e.name) == DocumentKind.CANVAS -> XnotesIcons.canvas
                                                    else -> XnotesIcons.note
                                                },
                                                null,
                                                tint = palette.accent.toComposeColor(),
                                                modifier = Modifier.size(20.dp),
                                            )
                                            Spacer(Modifier.width(10.dp))
                                            Text(stem, color = palette.text.toComposeColor(), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            }
        },
        confirmButton = {},
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { refreshTick++ }) { Text(stringResource(R.string.graph_refresh)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

/** Pick a standalone pixel-paint file (`.pcanva` holding a paint item) from the app's own storage. */
@Composable
fun PaintFilePickerDialog(
    editor: Editor,
    onCreate: (() -> Unit)? = null,
    onPick: (uri: String, name: String) -> Unit,
    onDismiss: () -> Unit,
) = NoteFilePickerDialog(editor, paintOnly = true, onCreate = onCreate, onPick = onPick, onDismiss = onDismiss)
