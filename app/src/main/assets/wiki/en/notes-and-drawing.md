# Notes, drawing, and pages

## Two document types

- **Notes (`.pnote`)** have fixed-size pages with a paper size and orientation. Use them for class notes, worksheets, PDF-backed annotations, and pages you may print or export.
- **Canvases (`.pcanva`)** are one endless surface. Use them for mind maps, large diagrams, and brainstorming that grows in any direction.

Both use the same ink, editing, selection, shapes, text flow engine, Math Studio, links, and table styling. A note manages pages; a canvas has one unbounded view with optional waypoints and a minimap. Internally pages use authoring-space pixel coordinates at 150 DPI: a 13 pt font renders at `13 × 150 / 72` page pixels, so exports preserve physical size. Infinite-canvas items live in content coordinates and are transformed by zoom/pan.

## Quick start

1. Pick a **notes folder** in setup or use the app-owned **Internal storage** location. Notes are saved automatically.
2. Create a **note** or **canvas** from Home. Keep documents open in **tabs**, optionally with split view.
3. Write with a stylus, or enable **Draw with finger** in Preferences → Touch and keys. Pinch to zoom and drag to pan.
4. Open **Preferences → Toolbar → Configure toolbars** to choose which tools appear and where the bar sits.
5. Use the **Insert** menu for images, camera, Scan pages, image pages, stickers, audio, note links, templates, sticky notes, and Math Studio instances. Clickable links (websites or in-note locations) live on selected text and items.

## Workspace, tabs, and chrome

- **Persistent tabs:** open multiple files at once; each tab keeps its own viewport, selection state, and back stack. Set **Open files in tabs** in Preferences → Notes, choose a tab memory budget (LRU unload/reopen), drag a tab onto a half to split, and use `Ctrl+Shift+T` to reopen the last closed tab.
- **Split view:** two independent panes side by side. Toolbars can be shared or independent; a shared split toolbar uses one layout for both panes.
- **Tray and top bar:** the strip above panes holds Home/back, Side panel, open tabs, and configurable right-side tools such as Preferences, Settings, Cast, Timers (Pomodoro/stopwatch), and Time with Battery. Long-press a toolbar/edge to relocate it; dock/float and size live in Preferences → Toolbar.
- **Side panel:** page thumbnails, table of contents/bookmarks, search results, and annotations list. It can be docked or floated as a sheet; Preferences → Home and files controls sidebar sections.
- **Floating or docked toolbars:** top, bottom, left, or right; Compact/Regular/Comfortable; live preview in the Toolbar preference; searchable drag-and-drop studio with saved workspaces, templates, per-section lanes, and hidden-shape/connector controls.
- **Pencilcase and zoom bar:** optional floating pencilcase stores saved pen/highlighter/shape presets with rename/reorder/remove/edit and width annotations (dot or number). The optional zoom bar shows the current zoom and lock state.
- **Liquid glass:** experimental Android 12+ blur/refraction behind floating chrome, in-window menus, side panels, and toolbars; Android 13+ uses the AGSL shader and intensity slider. Home/canvas remain solid. The page beneath is captured as a backdrop; content is never written elsewhere.
- **Home and navigation:** Home is the file browser; the sidebar switches to Recent, Templates, Pinned, Colours, Files, Sync, Trash, and About. See [Home, files, imports, and exports](home-and-files.md).

## Writing tools in detail

### Pen family

- **Pen:** pressure-sensitive freehand ink with adjustable thickness, opacity, pressure sensitivity, smoothing/stabilization (strength and crossover), trail, glow/neon, and width range.
- **Calligraphy:** broad-nib brush model that swells with pressure/direction and starts downstrokes thick when retracing a hairline.
- **Speed pen:** dynamic width driven by nib speed; configure Thinning, Smoothing, and Top speed. Width is stitched across page edges and kept on lift.
- **Tapered pen:** tapers the stroke ends with configurable tip width.
- **Dashed pen:** configure dash length and gap.
- **Highlighter:** translucent wide marker with Round or Square tip, Intensity/translucency, optional **Keep in background** (stays beneath later ink), **Straight line** ruled mode, **Inverse** darkening/lightening, **Snap to shapes**, scale lock, and **Expand range** (4–120 on, 4–40 off).
- **Shared options:** **Circle to select** turns a closed pen loop into a selection instead of ink; **Expand range** extends pen widths up to 100 following the curved width stops; widths snap to whole/half pixels; **Scale** keeps on-screen thickness constant while zooming.
- **Stabilization:** a 1-euro/adaptive filter steadies jitter; Strength and Crossover adjust how much and at what drawing speed it applies. Each tool remembers its own settings; the debug HUD can show stabilization telemetry.
- **Low-latency rendering:** standard devices use predicted/front-buffered wet ink; supported Onyx BOOX hardware uses the vendored Onyx SDK and A2 e-ink waveform. Wet ink is committed into vector strokes; the final file stores samples, tool config, and pressure, never a flattened bitmap.

### Pixel painting

- **New Painting:** from the explorer's create menu choose **New Painting**, name it, and pick the screen, 2048×2048 or 4096×4096 canvas. The painting is stored in a normal `.pcanva` file containing one native `paint` item with a white background layer and a transparent ink layer; opening it routes to the paint editor, and its explorer tile renders the painting.
- **Tools:** the top bar switches between brush, smudge, eraser, bucket fill, colour picker, shapes and selection. Brush presets are grouped into Basic, Sketch and Paint sets with preview strokes; size (1–400), opacity (1–100%) and stabilization (0–100%) are adjustable. Pen pressure scales brush size and opacity. Shapes reuse the shape picker and its fill/outline settings, with a live outline preview; hold a brush stroke still with *Snap held strokes to shapes* enabled to convert it into the recognized shape. Selection supports rectangle and lasso outlines, **Move** (one finger translates, two fingers scale and rotate), **Clear** and **Deselect**.
- **Layers:** the Layers popup has thumbnails and supports add, rename, show/hide, opacity, blend modes (normal, multiply, screen, overlay, darken, lighten, add), alpha lock, duplicate, merge down, clear, flip horizontally/vertically, move up/down and delete. Every pixel operation and layer change is undoable/redoable.
- **Reference images:** the toolbar's picture button (Reference images) opens the system image picker for either a **floating reference** or a **background reference**. The floating reference is a movable, corner-resizable window over the canvas whose image, position and size persist across sessions; close, hide, show, replace or remove it from the same menu. A background reference becomes a bottom layer labelled Reference (above the paper background), can be hidden/faded/deleted like other layers, and is editor-only: it is never exported, thumbnailed or rendered into notes and canvases.
- **Loading, detail and performance:** the loading screen shows the cached explorer preview while the bundle opens; full-size layers get a memory-budgeted sampled preview (2048 px for up to four artwork layers, then 1024/512 px as the stack deepens), opened quickly and refined in the background. Visible 512 px tiles load in batched row decodes with active-layer priority and sharpen progressively over the preview while zooming; live strokes only refresh the dirty preview region, and the layer list reuses cached thumbnails until pixels or the stack change.
- **Saving and compatibility:** edits autosave 1.2 s after the last change and save when closing. Layers are stored as PNG assets inside the existing `.pcanva` assets (`assets/image-NNN.png`) with optional per-layer metadata in the manifest; default `.pnote`/`.pcanva` files remain byte-identical. Dimensions are capped at 8192, layers at 64, and asset names are validated on load.

### Thickness tool

- **Toolbar presets:** the **Thickness** toolbar item (placed after the colour swatches on both bars and available in **Configure toolbars**) shows four presets — 2, 4, 7 and 12 dp by default — as pill-shaped marks whose height shows the width. Tap a preset to arm it; tap the armed preset again to open a slider and edit that preset's width. The choice applies as soon as it changes.
- **Follow thickness:** the hollow ring beside the presets toggles **Follow thickness**. When on, every tool in the follow set draws at the armed preset instead of its own base width, and the per-tool thickness sliders in the pen, eraser and shape popups show *Following the toolbar thickness* instead of editing an ignored width. Long-press the ring to open a chip filter and choose which groups follow: the pen family, highlighter, eraser and shape. Tools not included keep their own width; turning follow off restores every tool's own width.
- **Drag to restyle:** drag a preset off the toolbar onto a line/item or onto the current selection to set its stroke width as one undoable edit. A thickness pill follows the pointer and lines or selections preview the result before dropping; fills and text are left alone. Works on paged notes and infinite canvases.
- **Persistence:** presets, active preset, follow flag and follow set are saved in settings and included in settings backups; no `.pnote`/`.pcanva` format changes are needed.

### Ink layers

- **Layer manager:** add the **Layers** toolbar item (it is in the **Styles** group by default; configure it in **Configure toolbars**). On a paged note it opens the **Layers** side-panel tab; on an infinite canvas it opens a themed sheet. Layers are document-wide, so the same stack and active layer apply to every page of a note or the whole canvas.
- **Operations:** **Add layer** creates a layer above the active one and activates it. Tap a layer to make it active; use the eye button to show/hide and the lock button to lock/unlock. The three-dot menu offers rename, move up/down, duplicate, merge with another layer (only layers with matching visibility and unlocked state can be merged), move the current selection here, and delete (with confirmation). Every layer change and selection move is undoable and redoable; active-layer changes are immediate.
- **Drawing and editing:** new ink, shapes, text, images, sticky notes, tables, Math Studio results and pasted/imported content land on the active layer (when it is hidden or locked, on the topmost visible unlocked layer). Hidden layers are skipped by rendering, selection/hit-testing, erasers, text/link taps, low-resolution/sharp ink caches, thumbnails, casts and PDF/`.sdocx` exports. Locked or hidden landing layers refuse new content with a short explanation. Tape and audio recordings always sit above all layers; page paper images always remain at the bottom and visible.
- **Compatibility and performance:** layers are optional metadata in the native `.pnote`/`.pcanva` manifest (`layers`, `active_layer`, and per-item `layer` only when non-zero). Files that never use layers keep the old bytes and read as a single default layer in older builds; malformed or unknown layer IDs are adopted safely on load. With the default single layer, drawing/culling/caching keep their original constant-time fast paths, and layer filtering only runs once multiple layers exist.

### Eraser

- **Stroke** removes whole items; **Area** cuts touched strokes/shapes (and splits them into fragments); **Lasso** removes what the drawn loop encloses.
- **What to erase** filters item kinds: all ink, pen/highlighter/shapes/text boxes/images/tables/tape/audio/sticky/Math Studio markup as supported.
- **Grow with speed** enlarges the eraser during fast sweeps; **Size** sets radius; **Scale** keeps screen radius constant; **Switch back** returns to the previous pen after an erase; **Scribble erase** lets the active pen scribble to erase without switching; **PDF text-markup erasing** allows removing marks on PDF-backed notes.
- Straight highlighters cut with Area instead of being removed whole. Erase gestures repair only affected raster bands incrementally and use spatial index queries for hit tests.

### Shapes and snapping

- Shape picker categories include lines/arrows/connectors, basic geometry, polygons/polylines, stars/callouts/clouds, cylinders/tablets/cubes, flowcharts, **UML**, **Circuits**, **Logic**, function graphs, and smooth curves. Table options are also reachable through Shape settings.
- Options: **Perfect** proportions (squares/circles), **from centre**, fill, outline, dash/gap, corners, arrows/line ends, neon/glow, and connectors. Shapes snap rotation to the configured step and stay inside sticky notes when applicable.
- **Hold still to snap:** with *Snap held strokes to shapes* on in Preferences → Pen and stylus, pausing at the end of a freehand stroke converts it into a clean recognized shape (line, rectangle, circle, ellipse, polygon, polyline, smooth curve, or function graph). A snapped straight line remains editable from its endpoints until lift. The Ruler also supports hold-to-shape snapping.
- **Ruler:** move, rotate, resize, hold straight/snap lines, and transfer angles; it stays clear of the top bar and clears on close. A quick turn snaps the ruler to axes.
- **Eyedropper:** sample colours from page content or chrome with a loupe; it disarms cleanly when leaving tool/overlay state.

### Selection, Lasso, transforms, and clipboard

- **Select** defaults to **Lasso**; tap the armed Select button for its modal. Switch between **Select** and **Lasso**, filter item kinds, require **Only fully enclosed items**, use **Circle to select**, **Switch back**, **Snap to margins** (notes), and **Snap rotation** with **Step** Off/1°/15°/30°/45°/90°/180°.
- Selected items can be moved, resized, rotated, mirrored, restyled, grouped, reordered, copied, cut, duplicated, deleted, locked, or linked. The floating selection bar is configurable: tap to show/hide actions and long-press-drag between the bar and its 3-dot menu (audio rename/save/share/unlink, captions, labels, links, grouping, crop, Math destinations, table actions, etc.).
- The **Size** dialog handles mixed-size selections by width/height/percentage and locks aspect when requested. Selection chrome adapts contrast to the paper beneath it. Moving items can snap to page margins or a grid; images/shapes with captions move together.
- Copy/cut uses the Android clipboard plus in-app item clipboard; pasting a named item whose name exists creates `Name (2)` (and finds a free name across both folders/items); clipboard inspection uses the clip description rather than querying the provider on every touch.

### Text, rich flow, Markdown, code, and maths

- **Text:** native page text with font, size, colour, highlight, bold/italic/underline/strikethrough, alignment, links, and inline/display maths. The Text modal independently toggles **Markdown shortcuts**, **Detect equations** (`$...$`, `$$...$$`, `\(...\)`, `\[...\]`), **Slash commands**, and **Translate callout titles**.
- **Text box:** rich flow-layout box on paged notes and infinite canvases. Defaults for new boxes (Font, Size, Colour/Auto, Fill, Border, Thickness, Corners Sharp/Rounded/Soft/0–48) are set from the armed Text box modal; **Edit text** opens a selected box and **Change style** applies frame controls to it. Tap-and-drag sizes a new box; an auto-width tap creates a growing box. Box links are kept in PDFs and search matches.
- **Flow engine:** typed text, bullets, ordered lists, checklists, quotes/callouts, headings, rules, code blocks, tables, page breaks, and inline formulas are paragraphs in a shared reflow engine. Infinite-canvas reflow runs off-thread against detached snapshots; text boxes rasterise at 1×/2×/4× zoom density tiers.
- **Slash commands:** type `/` at a word start for headings, body, bullets, ordered lists, to-do, quote, callout types, code, table (`/table 3x4`), page break, text size/colour, maths, date, and time.
- **Code blocks:** tree-sitter highlighting for ASM, Bash, C, C++, CSS, Diff, Dockerfile, Go, HTML, Java, JavaScript, JSON, Kotlin, Lua, PHP, Python, Rust, TOML, TypeScript, XML, and YAML. Preferences → Text and code chooses the default Paste-as-Code language and imports a Helix-compatible `.toml` theme; code blocks use a monospace font and copied text preserves exact whitespace.
- **Maths keyboard:** Greek letters, operators, templates (fractions, powers, roots, integrals, sums, limits, matrices), ABC/Greek pages, swipeable pages, clear/backspace/caret/space/Enter, and plain-text-to-LaTeX entry. See [Math Studio and Calculator](math-studio.md).
- **Tables:** insert from the text format bar or `/table`; see [Tables and data](tables-and-data.md) for all table features.

### Tape, Insert space, Omit, Screenshot, and Magic wand

- **Tape:** tap the armed Tape tool for its modal with live preview: Straight/Rectangle/Freehand modes, Solid/Stripes/Dots/Grid patterns, colour override, Thickness (strips/bands), Scale, and Reveal all/Cover all for every tape in the note/canvas. Tap a tape to peel/cover it; tape hides content until revealed.
- **Insert space:** drag on a page or canvas to open room and push content aside; drag the other way or use options to close it. Room colour swatches, split-items-in-half, edges, and full-stroke/room/margin colour painting match Sponka behaviour. Inserted space is undoable and persists in the note. Blank room bands can be collapsed by Omit.
- **Omit (paged notes only):** while armed, a hovering pen previews the cut line. Drag a vertical range to collapse it behind a double-line marker and pull following content up. Hidden strokes/items, PDF background/text bands, typed flow, and inserted-space blank bands stay saved; tapping the marker or its chevron shows/hides omitted content in place, and its × restores/removes the omission. Options set marker band colour (room swatches) and whether crossed items split or stay whole. State and undo/redo are saved with the note.
- **Screenshot:** drag a rectangle on a paged note to freeze a region; drag its eight handles to resize or drag inside to move; use **Copy as image**, **Duplicate** beside the capture, or **Share** from the floating bar. A finger can adjust the capture, and handles stay active through the gesture.
- **Magic wand:** temporary disappearing ink for ephemeral marks; it never persists after the configured disappearance.

### Pan and zoom

- **Pan tool:** tap armed Pan for its modal: **Pan along** X/Y/Zoom toggles, **Sensitivity** 1–10, **Glide**, and Reset. Two fingers pan from any tool. Optional zoom lock can restrict single-/double-finger pan depending on Preferences → Touch and keys.
- **Zoom:** pinch, toolbar zoom buttons, zoom menu with saved favourite zooms, Fit width/page, Fit all on canvas, persistent zoom bar option. Note zoom limits are configured per device in Preferences → Notes (canvas limits separate: default 2%–6400%; note limits 20%–1600% when enabled). A zoom/lock pill appears while pinching.
- **Autoscroll:** available from the View menu with speed control; hidden speed while off.

## Links and navigation

Polars separates three link behaviours:

- **Note links:** **Insert → Insert note link…** places a themed button card that opens another `.pnote`/`.pcanva` or a page/coordinate of this note. Tapping opens in a new tab or split pane depending on context. Self-links can target a picked page coordinate using a marker picker with pan/zoom/scroll/outline navigation, red X cancel, and green check confirm; long-press insertion anchors to the page where requested. Button labels wrap and centre their full label/page summary without truncation/clipping and keep a locked aspect. Links persist in the note; edges to other notes contribute to the **Graph**, a rebuildable cache repopulated from opened notes/Graph rescans.
- **Back stack:** self note-link and PDF clickable-link jumps push onto a shared back stack, so Back returns through visited locations in order without leaving the note. Tapping a normal back button closing the pane uses the normal guarded close path.
- **Clickable links:** select flow text and use the format bar link action, select an item and use **Add/Edit link**, or select PDF text and choose the link action. A clickable link opens a **website** (or `mailto:`) or jumps to a **location in this note**; coordinate links use the same marker picker. Clickable links are preserved on infinite-canvas items, in document/canvas codecs, sync, PDF export/link annotations, and search/index updates. On PDF text selection, the note icon creates a note link and the chain icon creates a clickable link. Long-press or overflow menus clarify link kinds and self-heal stale links.

## Pages, PDFs, and reading

- **Pages:** add, duplicate, delete, reorder, rotate, resize/change page size, and mix portrait/landscape pages. Page styles/templates set paper colour, ruling/pattern (lines, grid, dots, custom, images), margins, and page shape. Page border visibility, side margins, and background room/margin colours are configurable.
- **Templates:** 20+ built-in page templates plus imported `.xtemplate` files, image-derived templates, AI-generated templates from the bundled guide, and reusable note/canvas templates saved from the explorer menu.
- **PDF-backed notes vs editable notes:** target/application imports PDFs either as PDF-backed notes (vector/page rendered by PDFium, with ink/shapes/text/highlight/underline/strikeout/comment/link annotation) or converts them to editable Polars notes. Automatic folder scan imports `.pdf` files beside existing notes silently as PDF-backed notes; manual imports follow Ask / keep-as-PDF / convert-to-note policy in Preferences → Home and files. If a PDF changes in another app, Polars asks which version to keep.
- **PDF filters and annotations:** invert, sepia, contrast, brightness, multiply, screen, and keep-images-out-of-inversion are per-theme (light/dark defaults) and per note; markup selection/annotation, link following, page thumbnails, bookmarks, outline navigation, and heading-derived export bookmarks.
- **Reader mode / read-only:** Reader mode locks a note to navigation, search, zoom, and reading islands. The separate read-only reader opens MD, DOCX, PPTX, XLSX, CSV, and PDF files in a scriptless, network-disabled WebView with find/zoom/light-dark and conversion to editable notes or printed/exported PDF. Unsupported/truncated files fail safely.
- **PDF export:** vector output uses PDFBox/PDFium paths: strokes are written as vector paths/groups (highlighter/translucent ink preserved), text as selectable text with links/bookmarks, equations/images embedded; multi-page export runs in a foreground service and writes through a staged commit path. A note can also be embedded inside/updated in a PDF (owner-protected PDFs supported) and PDF pages can be shared after flushing pending page updates.
- **Page thumbnails and memory:** paged layers are cached as full-width bands under a memory budget (automatic = 12 screens capped at 1/16 RAM, 64 MiB floor; manual in MiB steps up to 1/4 RAM and 1,024 MiB), shared by split panes and recycled on eviction. Thumbnail disk cache is bounded.
- **Infinite canvases:** pan in any direction, minimap overview (toggle persisted), saved named waypoints, background styles (pattern/spacing/colour/opacity/paper colour/invert), canvas zoom range, items stored in world coordinates, per-frame spatial-grid culling, vector/LOD stroke refinement, and independent Math Studio instances/sticky notes/text boxes/tables/links.

## Keyboard, stylus, and gesture shortcuts

- Default paged-note tool keys: `P` Pen, `C` Calligraphy, `H` Highlighter, `E` Eraser, `V` Select, `L` Lasso, `S` Shape, `T` Text. Arrow/Page keys turn pages; `Home`/sidebar and tabs have shortcut support; `Ctrl+Z`/`Ctrl+Y` (`Ctrl+Shift+Z`) undo/redo; `Ctrl+S` saves; `Ctrl+Shift+T` reopens the last closed tab; other shortcuts control pages, zoom, fullscreen and chat panel. Key mappings are configurable in Preferences.
- **Stylus support:** Samsung S Pen, OnePlus Stylo, Xiaomi Focus Pen Pro, Redmi Smart Pen (2 side buttons), Positivo Vision Pen, HONOR Magic-Pencil 4s, Huawei M-Pencil 3, Lenovo Tab Pen Plus, plus generic Android button/hover/double-tap mapping, stylus offset/calibration, and Onyx BOOX low-latency path. Two-/three-/four-finger taps and volume-key page turns are configurable.
- **Hover and side buttons:** assign Hold tool (Eraser/Pan/Select/None) and Click action (Undo/Redo/toggles/Previous page/Tool settings/Hide tabs/Debug/None) per button; hover-work toggle for Eraser/Pan.

## Limits and troubleshooting

- **Palm rejection:** a stylus drawing rejects palm touches; a finger pans/zooms when Draw with finger is off. If drawing lags or flickers on a device, try disabling front buffering in Preferences → Device.
- **Stylus ink offset:** run Stylus calibration or adjust X/Y offsets in Preferences → Pen and stylus.
- **PDF renders blank/incorrect:** PDFs are rendered by the bundled PDFium; check the file opens in the Reader and inspect page filters/inversion. Corrupted files are rejected rather than overwriting a note.
- **Omitted content disappeared:** it is hidden, not deleted. Arm Omit and tap the marker/chevron to reveal, or remove the omission with ×. Insert-space blank bands return when revealed/restored.
- **Note changes not saved:** notes outside the granted folder tree are edited in memory and require Save As/holding behaviour; folder notes autosave after 1.2 s debounce. Check the title/status indicator and use Ctrl+S/close guard.
- **Table/link gaps:** see [Tables and data](tables-and-data.md) and [Math Studio and Calculator](math-studio.md); [LLM chat and VLM tools](llm-and-vlm-tools.md) covers AI features.
