package com.xnotes.ui

import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.toArgb
import com.dk.kuiver.renderer.KuiverViewer
import com.dk.kuiver.renderer.KuiverViewerConfig
import com.dk.kuiver.SelectionMode
import com.dk.kuiver.model.buildKuiver
import com.dk.kuiver.model.KuiverEdge
import com.dk.kuiver.model.KuiverNode
import com.dk.kuiver.model.layout.LayoutConfig
import com.dk.kuiver.model.layout.LayoutDirection
import com.dk.kuiver.renderer.KuiverInteractionCallbacks
import com.dk.kuiver.rememberKuiverViewerState
import com.dk.kuiver.ui.EdgeContentWithLabel
import com.dk.kuiver.ui.EdgeLabelStyle
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.core.links.GraphLayout
import com.xnotes.core.model.NoteLinkItem
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Graph: an overview of which files link to which. A root file is picked (or all
 * files shown), nodes open their note on tap, and the view switches between a
 * force-directed graph and a tree from the root — mirroring the reference app's
 * graph screen, over the SAF link index instead of plain paths.
 */
@Composable
internal fun GraphPane(
    editor: Editor,
    sidebarOpen: Boolean,
    onShowSidebar: () -> Unit,
    onBackToHome: () -> Unit,
    onOpenFile: (String) -> Unit,
) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val root = editor.browseRoot
    val scope = rememberCoroutineScope()
    var refreshTick by remember { mutableIntStateOf(0) }
    var graph by remember { mutableStateOf<Editor.LinkGraph?>(null) }
    // Set once the first full pass completes, so a genuinely empty vault ("no notes") never
    // flashes while that pass is still running. There is no loading state on this screen:
    // the cached index paints at once and every rescan happens silently in the background.
    var settled by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var loadJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    /** (Re)build the graph silently: paint the cached index at once, then rescan behind it.
     * Nothing here ever shows a loading state; content swaps in when it is ready. */
    fun reload() {
        if (loadJob?.isActive == true) return
        loadJob = scope.launch {
            try {
                // Instant first paint straight from the index: no folder walk, no file reads.
                graph = withContext(Dispatchers.IO) { editor.cachedLinkGraph() }
                val listed = withContext(Dispatchers.IO) { editor.listGraphNotes() }
                if (listed == null) {
                    // Listing failed (folder gone?): keep whatever is on screen; complain only
                    // when there is nothing to show at all.
                    if (graph == null) error = context.getString(R.string.graph_failed)
                    return@launch
                }
                val fresh = withContext(Dispatchers.IO) { editor.refreshLinkGraph(listed) }
                graph = fresh
                error = null
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (graph == null) error = context.getString(R.string.graph_failed)
            } finally {
                settled = true
            }
        }
    }
    LaunchedEffect(root, refreshTick, editor.noteOpen) {
        if (root == null) {
            graph = null
            settled = false
        } else {
            reload()
        }
    }

    var rootUri by remember { mutableStateOf<String?>(null) }
    var showAll by remember { mutableStateOf(false) }
    var treeMode by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var selectedUri by remember { mutableStateOf<String?>(null) }

    // Nodes are stable file ids, never names or reusable URIs: moves and renames keep an edge,
    // and a new file taking a deleted file's name/URI gets a fresh node with no inherited edges.
    val files = remember(graph) { (graph?.files.orEmpty()).associate { it.id to it.name } }
    val fileUris = remember(graph) { (graph?.files.orEmpty()).associate { it.id to it.uri } }
    val uriToId = remember(graph) { (graph?.files.orEmpty()).associate { it.uri to it.id } }
    fun resolveTarget(source: String, target: String): String? {
        if (target.isBlank()) return source // a blank target is a self-link
        if (target in files) return target
        return uriToId[target]
    }
    val adjacency = remember(graph, files) {
        val adj = HashMap<String, List<String>>()
        for ((source, edges) in graph?.edges.orEmpty()) {
            if (source !in files) continue
            adj[source] = edges.mapNotNull { resolveTarget(source, it.targetId) }.distinct()
        }
        adj
    }
    LaunchedEffect(files) {
        if (rootUri != null && rootUri !in files) {
            rootUri = null
            treeMode = false
        }
        if (selectedUri != null && selectedUri !in files) selectedUri = null
    }

    SponkaSheetPane(Modifier.fillMaxSize(), maxWidth = null) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!sidebarOpen) {
                RoundButton(
                    XnotesIcons.menu,
                    stringResource(R.string.show_sidebar),
                    40.dp,
                    onClick = onShowSidebar,
                )
            }
            SponkaPaneHeader(
                title = stringResource(R.string.graph),
                modifier = Modifier.weight(1f),
                icon = XnotesIcons.graph,
                trailing = {
                    PanelChip(
                        stringResource(R.string.home),
                        icon = XnotesIcons.home,
                        onClick = onBackToHome,
                    )
                    RoundButton(
                        XnotesIcons.redo,
                        stringResource(R.string.graph_refresh),
                        36.dp,
                        onClick = { refreshTick++ },
                    )
                },
            )
        }
        Spacer(Modifier.height(10.dp))
        if (root == null) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                PanelCard(
                    modifier = Modifier.widthIn(max = 420.dp),
                    padding = PaddingValues(20.dp),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(XnotesIcons.folder, null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(26.dp))
                        Text(
                            stringResource(R.string.graph_no_folder),
                            color = palette.textDim.toComposeColor(),
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
            return@SponkaSheetPane
        }
        // --- root search + view toggles: always visible, never gated on loading ---
        PanelCard(padding = PaddingValues(10.dp)) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        ExplorerSearchField(query, { query = it }, expandedWidth = 320.dp)
                        // Inline suggestions, not a popup menu: a popup steals window focus and
                        // force-closes the keyboard while typing. This list never takes focus.
                        val matches = remember(query, files) {
                            val q = query.trim().lowercase()
                            if (q.isEmpty()) emptyList()
                            else files.entries.filter { it.value.lowercase().contains(q) }.sortedBy { it.value }.take(8)
                        }
                        if (query.isNotBlank() && matches.isNotEmpty()) {
                            val suggestionShape = MaterialTheme.shapes.medium
                            Column(
                                Modifier.fillMaxWidth().padding(top = 4.dp)
                                    .clip(suggestionShape)
                                    .background(panelColors().card)
                                    .border(1.dp, palette.border.toComposeColor(), suggestionShape)
                                    .padding(vertical = 4.dp),
                            ) {
                                for (m in matches) {
                                    Row(
                                        Modifier.fillMaxWidth().clickable {
                                            rootUri = m.key
                                            selectedUri = m.key
                                            showAll = false
                                            query = ""
                                        }.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(XnotesIcons.file, null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(15.dp))
                                        Text(
                                            m.value, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            color = palette.text.toComposeColor(), fontSize = 14.sp,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Row(
                        Modifier.padding(top = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PanelChip(
                            stringResource(R.string.graph_all),
                            selected = showAll && rootUri == null,
                            icon = XnotesIcons.pages,
                            onClick = {
                                if (showAll && rootUri == null) showAll = false
                                else {
                                    showAll = true
                                    rootUri = null
                                    treeMode = false
                                }
                            },
                        )
                        PanelChip(
                            if (treeMode) stringResource(R.string.graph_tree) else stringResource(R.string.graph_graph),
                            selected = treeMode,
                            enabled = rootUri != null,
                            icon = if (treeMode) XnotesIcons.layers else XnotesIcons.graph,
                            onClick = { treeMode = !treeMode },
                        )
                    }
                }
                rootUri?.let { r ->
                    val rootShape = MaterialTheme.shapes.small
                    Row(
                        Modifier.fillMaxWidth().clip(rootShape)
                            .background(panelColors().well)
                            .border(1.dp, palette.border.toComposeColor(), rootShape)
                            .padding(start = 10.dp, top = 2.dp, end = 4.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(XnotesIcons.link, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(15.dp))
                        Text(
                            stringResource(R.string.graph_root, files[r] ?: r),
                            color = palette.textDim.toComposeColor(), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        PanelChip(stringResource(R.string.clear), icon = XnotesIcons.close) {
                            rootUri = null
                            treeMode = false
                            showAll = true
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        // Content gates only affect the canvas area below: search and toggles above
        // stay visible and usable at all times.
        val data = graph
        if (data == null) {
            // No indicators of any kind here: while the first pass runs, the search
            // and toggles above stay usable over a blank canvas. Only a hard failure
            // with nothing to show earns text (plus a retry).
            if (error != null) {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    PanelCard(
                        modifier = Modifier.widthIn(max = 420.dp),
                        padding = PaddingValues(20.dp),
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(XnotesIcons.alert, null, tint = palette.danger.toComposeColor(), modifier = Modifier.size(24.dp))
                            Text(error!!, color = palette.textDim.toComposeColor(), fontSize = 14.sp, textAlign = TextAlign.Center)
                            SponkaButton(
                                label = stringResource(R.string.retry),
                                kind = ButtonKind.CONFIRM,
                                icon = XnotesIcons.redo,
                                onClick = { refreshTick++ },
                            )
                        }
                    }
                }
            } else {
                Box(Modifier.fillMaxWidth().weight(1f)) {}
            }
            return@SponkaSheetPane
        }
        if (data.files.isEmpty()) {
            // Genuinely empty only once a pass has settled; otherwise the first
            // background pass is still running and the canvas stays blank, not wrong.
            if (settled) {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    PanelCard(
                        modifier = Modifier.widthIn(max = 420.dp),
                        padding = PaddingValues(20.dp),
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(XnotesIcons.note, null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(24.dp))
                            Text(
                                stringResource(R.string.graph_no_notes),
                                color = palette.textDim.toComposeColor(),
                                fontSize = 14.sp,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
                return@SponkaSheetPane
            }
            Box(Modifier.fillMaxWidth().weight(1f)) {}
            return@SponkaSheetPane
        }

        // --- canvas: rendered by the vendored kuiver graph package (hierarchical
        // tree or force-directed), which measures real node content and routes
        // arrowed, labeled edges. See app/src/main/java/com/dk/kuiver/README.md.
        val useTree = treeMode && rootUri != null && rootUri in files
        val visible = remember(rootUri, files, adjacency, showAll) {
            GraphLayout.visibleFrom(rootUri, files.keys, adjacency, showAll)
        }
        // Remembered: a fresh list every frame would restart the layout below forever.
        val cappedNodes: Pair<List<String>, Int> = remember(visible, rootUri, selectedUri) {
            if (visible.size > MAX_GRAPH_NODES) {
                // Keep the root (and the selection) while cutting the tail, like the reference cap.
                val keep = LinkedHashSet<String>()
                rootUri?.let { keep.add(it) }
                selectedUri?.let { keep.add(it) }
                for (u in visible) {
                    if (keep.size >= MAX_GRAPH_NODES) break
                    keep.add(u)
                }
                keep.toList() to (visible.size - keep.size)
            } else {
                visible to 0
            }
        }
        val capped = cappedNodes.first
        val truncated = cappedNodes.second
        val visibleSet = remember(capped) { capped.toSet() }
        // One entry per link; parallel links between the same pair fan out by id.
        val linkEdges = remember(capped, graph) {
            val out = ArrayList<GraphLinkEdge>()
            var k = 0
            for (from in capped) {
                for (e in graph?.edges?.get(from).orEmpty()) {
                    val to = resolveTarget(from, e.targetId) ?: continue
                    if (to !in visibleSet) continue
                    out.add(GraphLinkEdge(from, to, "$from->$to#$k", NoteLinkItem.formatPages(e.targetPages), e.colorArgb))
                    k++
                }
            }
            out
        }
        val kGraph = remember(capped, linkEdges) {
            buildKuiver {
                for (u in capped) addNode(KuiverNode(u))
                for (e in linkEdges) addEdge(KuiverEdge(e.from, e.to, id = e.id))
            }
        }
        val layoutConfig = remember(useTree, linkEdges.size) {
            if (useTree) LayoutConfig.Hierarchical(
                direction = LayoutDirection.VERTICAL,
                levelSpacing = 130.dp,
                nodeSpacing = 80.dp,
            )
            else LayoutConfig.ForceDirected(
                iterations = (360 - linkEdges.size * 2).coerceIn(60, 320),
            )
        }
        val surface = palette.surface.toComposeColor()
        val selectionFill = palette.selectionBackground.toComposeColor()
        val selectionInk = palette.selectionForeground.toComposeColor()
        val onSurface = palette.text.toComposeColor()
        val dim = palette.textDim.toComposeColor()
        val accent = palette.accent.toComposeColor()
        val border = palette.border.toComposeColor()
        val edgeMeta = remember(linkEdges) { linkEdges.associate { it.id to (it.label to it.colorArgb) } }
        key(useTree) {
            val viewerState = rememberKuiverViewerState(initialKuiver = kGraph, layoutConfig = layoutConfig)
            LaunchedEffect(kGraph) { viewerState.updateKuiver(kGraph) }
            LaunchedEffect(selectedUri) {
                val sel = selectedUri
                if (sel == null || sel !in visibleSet) viewerState.interaction.clearSelection()
                else runCatching { viewerState.interaction.select(sel) }
            }
            PanelCard(
                modifier = Modifier.fillMaxWidth().weight(1f),
                padding = PaddingValues(0.dp),
            ) {
                val canvasShape = MaterialTheme.shapes.medium
                Box(
                    Modifier.fillMaxSize().clip(canvasShape)
                        .background(panelColors().well)
                        .border(1.dp, border, canvasShape),
                ) {
                    KuiverViewer(
                        state = viewerState,
                        modifier = Modifier.fillMaxSize(),
                        config = KuiverViewerConfig(
                            fitToContent = true,
                            selectionMode = SelectionMode.SINGLE,
                            nodeDragEnabled = true,
                            minScale = 0.2f,
                            maxScale = 3f,
                        ),
                        callbacks = KuiverInteractionCallbacks(
                            onNodeClick = { selectedUri = it.id },
                            onCanvasClick = { selectedUri = null },
                        ),
                        nodeContent = { node ->
                            val name = files[node.id] ?: node.id
                            val isRoot = node.id == rootUri
                            val chosen = isRoot || isSelected
                            val nodeShape = MaterialTheme.shapes.medium
                            Box(
                                modifier = Modifier.clip(nodeShape)
                                    .background(if (chosen) selectionFill else surface)
                                    .border(
                                        if (chosen) 2.dp else 1.dp,
                                        if (chosen) accent else border,
                                        nodeShape,
                                    )
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    name,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 150.dp),
                                    color = if (chosen) selectionInk else onSurface,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        },
                        edgeContent = { edge, from, to ->
                            val (label, colorArgb) = edgeMeta[edge.id] ?: ("" to dim.toArgb())
                            EdgeContentWithLabel(
                                from = from,
                                to = to,
                                label = label.ifEmpty { null },
                                labelStyle = EdgeLabelStyle(
                                    textColor = onSurface,
                                    backgroundColor = surface.copy(alpha = 0.92f),
                                    fontSize = 12.sp,
                                ),
                                color = Color(colorArgb),
                                showArrow = true,
                                isSelfLoop = edge.fromId == edge.toId,
                                enableCurve = useTree,
                            )
                        },
                    )
                    if (truncated > 0) {
                        val pillShape = MaterialTheme.shapes.small
                        Box(
                            Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp)
                                .clip(pillShape).background(surface)
                                .border(1.dp, border, pillShape)
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            Text(
                                stringResource(R.string.graph_truncated, capped.size, visible.size),
                                color = palette.textDim.toComposeColor(), fontSize = 12.sp,
                            )
                        }
                    }
                    Box(Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 8.dp)) {
                        RoundButton(
                            XnotesIcons.fit,
                            stringResource(R.string.graph_fit),
                            38.dp,
                            onClick = { scope.launch { viewerState.centerGraph() } },
                        )
                    }
                }
            }
        }
        // --- selection details: every file it links to ---
        selectedUri?.let { sel ->
            val name = files[sel] ?: sel
            val outgoing = remember(sel, graph) { graph?.edges?.get(sel).orEmpty() }
            PanelCard(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                padding = PaddingValues(12.dp),
            ) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            Modifier.size(28.dp).clip(MaterialTheme.shapes.small).background(panelColors().well),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(XnotesIcons.link, null, tint = accent, modifier = Modifier.size(15.dp))
                        }
                        Text(
                            name,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.text.toComposeColor(),
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(horizontal = 2.dp),
                        )
                        PanelChip(stringResource(R.string.graph_from_here)) {
                            rootUri = sel
                            showAll = false
                        }
                        PanelChip(stringResource(R.string.open)) { fileUris[sel]?.let(onOpenFile) }
                        PanelChip(stringResource(R.string.clear), icon = XnotesIcons.close) { selectedUri = null }
                    }
                    if (outgoing.isEmpty()) {
                        Text(
                            stringResource(R.string.graph_no_outgoing),
                            color = palette.textDim.toComposeColor(), fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = 2.dp),
                        )
                    } else {
                        LazyColumn(Modifier.fillMaxWidth().height((outgoing.size.coerceAtMost(4) * 40).dp)) {
                            items(outgoing, key = { "${it.targetId}#${it.sourcePage}#${it.label}" }) { edge ->
                                // A blank target is a self-link: it points at this file.
                                val targetId = resolveTarget(sel, edge.targetId)
                                val targetKnown = targetId != null
                                Row(
                                    Modifier.fillMaxWidth().height(40.dp).clip(MaterialTheme.shapes.small)
                                        .clickable(enabled = targetKnown) {
                                            targetId?.let {
                                                selectedUri = it
                                                if (it !in visibleSet) {
                                                    rootUri = it
                                                    showAll = false
                                                }
                                            }
                                        }.padding(horizontal = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(Modifier.size(10.dp).clip(CircleShape).background(Color(edge.colorArgb)))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        if (targetKnown) files[targetId!!]!! else edge.targetName.ifEmpty { edge.targetId },
                                        color = palette.text.toComposeColor(), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        NoteLinkItem.formatPages(edge.targetPages),
                                        color = palette.textDim.toComposeColor(), fontSize = 12.sp,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private const val MAX_GRAPH_NODES = 250

/** One drawn edge between two files: its endpoints, unique id, label and color. */
private data class GraphLinkEdge(
    val from: String,
    val to: String,
    val id: String,
    val label: String,
    val colorArgb: Int,
)
