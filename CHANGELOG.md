# Changelog

## 1.0.04 — 2026-12-27

Version code: `109`

### Reliable, instant-saving high-DPI paintings

- Fixed high-DPI painting edits disappearing when an autosave raced a newer stroke: cleanup of superseded layer files now deletes only files created by that save, never live source PNGs reused by unchanged layers. Reopening a painting now waits for any background save to finish first.
- Closing a standalone painting now returns to Browse immediately while the full bundle write finishes on the background paint scope; the explorer tile is refreshed instantly from the engine’s sampled previews instead of re-decoding full-resolution layers.
- Undo/redo now marks only the layers whose pixels changed dirty, instead of forcing every layer to be re-encoded on the next save.
- Layer temp files referenced by undo/redo history are preserved across saves, and transient canvas/note thumbnails and exports now delete paint-layer extracts (no more multi-megabyte temp leaks per Browse refresh).
- Large-layer materialization avoids a second full-size bitmap copy on very large canvases, and autosave/close surfaces a save error instead of failing silently.

### Faster Home, Browse and Templates

- Home, Browse and Recent now paint immediately: Recent and pinned shelves are seeded synchronously from the persisted recent/pin lists (no `Loading…` frame), then enriched in the background with fewer SAF queries (one combined query per recent, sidecar data cached once per parent folder). Pinned notes no longer block the folder listing.
- Folder item counts are resolved concurrently during the initial listing and subfolder prefetch, persisted by folder mtime, and read synchronously when rows compose — names, colors and counts appear in the same frame instead of a late count pop-in. Count warm-up in `awaitInitialListing` is parallelized with metadata, templates, pins and color names instead of running sequentially.
- Templates (Templates view and Use template dialog) use a focused cached listing of the `.xnote/note-templates` folder, prewarmed during initial load and refreshed in the background; reopening shows cached rows instantly without a loading flash.
- Removed the duplicate root folder listing in `prewarmBackstage` and kept background refresh quiet in place.

### Stored audio transcripts and steadier long-recording transcription

- Completed audio transcripts are now saved on the audio item inside the note/canvas manifest (`transcript`, schema v3) and autosaved, so reopening a transcript pane or the note shows the stored text immediately without running speech recognition again. **Transcribe again** overwrites it from the preserved audio; an empty stored transcript records “no speech” instead of retrying on every open. The transcript pane shows a saved indicator, and companion wire sync carries the transcript with the audio item.
- Improved on-device transcription of long recordings for the optional Whisper Tiny model while leaving live dictation behavior unchanged: long audio chunks are trimmed to speech, near-silent chunks are skipped, decoder confidence (average log-probability), no-speech probability, compression-ratio loop checks and duplicate-chunk filtering reject hallucinated text, and the transcript pane displays percentage progress. No-speech and low-confidence retries use mild sampling fallback; clean speech is kept as before.
- Updated the manifest schema to version 3 with a 2→3 migration step, codec round-trip tests, speech filter tests, and privacy/wiki documentation for stored transcripts.

### Faster opening, paint loading screen and versioned bundles

- Removed the **Port old notes** tool from Preferences → Encryption; legacy fork shapes still load and convert to current shapes automatically when notes open.
- Made opening every file faster: seekable `.pnote`/`.pcanva` files now read the ZIP central directory directly, parse the manifest from the end without scanning stored assets, and copy stored assets straight to their work files with channel transfers; cloud pipes and encrypted folders use a 128 KiB read-ahead buffer and larger copy buffers. The explorer's `.pcanva` paint check and `CanvasCodec`/`DocumentCodec` peeks now read only the manifest.
- Reworked the paint engine to open with small sampled previews instead of decoding every full-resolution layer tile up front. Full 512 px tiles load lazily on demand while zooming or editing in the background, previews are patched in place after edits, untouched layers still reuse their original PNG bytes on save, and edited lazy layers merge their tiles over the source PNG so no pixels are lost. Very large paintings open in a fraction of the previous time and use far less memory at fit view.
- Further improved pixel-paint loading, canvas sharpness and interaction performance: preview memory is budgeted across full-size layers (2048 px for 1–4 layers, 1024 px for up to 16, 512 px for deeper stacks, ignoring 1×1 solid placeholders), opening uses fast 1024 px previews upgraded in the background top-layer-first, and the loading screen immediately shows the cached explorer preview. Lazy tile loads batch each visible tile row into one region decode with a per-frame request budget prioritised to the active layer; drawing switches to tiles as soon as previews are magnified and fills already-loaded cells sharply while missing cells keep the preview fallback until they arrive. Live strokes patch only the dirty preview rectangle, stroke commit no longer re-marks every loaded tile stale, save snapshots skip preview repairs under the engine lock, and layer thumbnails are cached by engine revision and rendered outside that lock.
- Fourth canvas performance pass: exported/flattened paintings now take a short copy-on-write engine snapshot (including copies of any in-progress stroke tiles and open source-PNG descriptors) and composite off-lock, decoding each lazy layer straight to the capped export scale one layer at a time instead of materializing every full-resolution layer under the engine lock. This removes the export UI freeze and the multi-hundred-MiB-per-layer transient memory spike on 4K/8K paintings.
- Third canvas performance pass: made pixel-paint layer clear an O(1) sparse undoable operation (no full-layer materialization or transparent tile allocation), reused a single `AndroidRenderer`/native `Canvas` per raster surface (with base save-state reset between binds) to cut Paint/Path/math-ink churn on cache rebuilds and appends, and made the image-inversion Paint/ColorMatrix lazy.
- Further canvas optimization: replaced the fixed 64×-zoom infinite-canvas tessellation tolerance with a 12-level half-pixel screen-error Lod ladder (0.5 content px at 1× zoom, exact only at max zoom), and tracked/refined all direct-meshed geometry items (strokes, shapes, connectors, tape, stickies, audio pills) as zoom changes, with updated Lod tests.
- Second canvas performance pass: rewrote pixel-paint bucket fill as a tile-local scanline fill with a bounded row cache (no full-layer materialization or W×H `IntArray`), wired the configured/automatic page cache byte budget into `CanvasState` to evict off-screen cached pages and highlighters when over budget, and documented progress in `docs/performance-optimization-plan.md`.
- Added a consolidated canvas/paint performance plan (`docs/performance-optimization-plan.md`) and completed the first low-risk optimization pass: fixed unreachable front-buffer capsule rendering and avoided padding tail copies with unused rail arrays, removed the unused GL depth attachment/clear and `NONE` background fullscreen pass, fixed texture-cache eviction/pending-decode bookkeeping, skipped redundant `InkShader` uniform resets, skipped overdraw of soft ink under an exact sharp paged frame, linearized highlighter-plan construction, switched eraser grids to geometry-free `cullBounds()`, and in pixel paint removed the tile-bitmap retention map, made picking use loaded tiles/previews without synchronous PNG decoding, and restricted export flattening to visible artwork layers. Also shared immutable COW tile bitmaps when duplicating paint layers, skipped obsolete queued canvas-paint flatten jobs, and reused `AndroidRenderer` scratch paths/primitive save stacks to cut per-frame allocations.
- Added a full-screen loading screen to the paint editor with the painting title, an indeterminate spinner and layer preparation progress; the “Couldn’t open the painting” screen now appears only after a real failure (with Close/Back), never while a heavy file is still loading. Added English, Brazilian Portuguese and Simplified Chinese strings.
- Introduced schema-versioned `.pnote`/`.pcanva` bundles (`version` 2, writer version 109) with a migration registry: v1 notes/canvases still load and upgrade transparently (including legacy ink compaction and borrowed template settings), v2 paint layer metadata records layer pixel sizes (`w`/`h`) so opening no longer probes every layer PNG, and unknown future versions are rejected instead of misread. Added codec, channel-read and migration tests plus an on-device paint lazy-load test.

### Modernised Home and Browse explorer views

- Reworked the Home and file-browsing surfaces across **Grid, Gallery, List, Columns and Timeline** in the same flat sheet/card theming as the New encrypted folder dialog: rounded large sheet panels, quiet bordered card tiles, pill-like folder chips and filter controls, consistent typography and spacing, softer selection states, and subtle divider-free list rows.
- Modernised **Home shelves** (Recent, Pinned notes, pinned folders and folder heading), the folder header, breadcrumb/search pill, layout switcher, selection bar, empty states and the locked-vault gate with sheet-styled cards and rounded controls.
- Kept scrolling and rendering lightweight: flat surfaces instead of heavy shadows, fewer per-row hairline nodes, explicit lazy grids/rows with stable keys, and the existing thumbnail prefetch/caching pipeline untouched.

### Renamed tab buttons and panels

- Renamed the **Compute & processes** tab-bar button and its floating panel/modal to **Python engine** (English) / **Motor Python** (Brazilian Portuguese).
- Renamed the **Current context TODOs** tab-bar button and its floating pane/bottom-sheet modal to **Note TODOs** (English) / **TODOs da nota** (Brazilian Portuguese).

### Floating action bar styling

- Restyled the floating **Go Back / Forget** link-history bar and the floating **Cancel / Apply** crop bar to match the app's dialog sheet and `SheetButton` theme from the New encrypted folder dialog: panel sheet surface with rounded large corners and hairline border, 44 dp rounded buttons with 14 sp medium labels and leading icons, accent-filled primary actions and plain card secondary actions.

### Pen group panel layout

- Narrowed the pen group settings panel to a compact maximum width of 340 dp and always arranged the six writing tools in a two-row, three-column grid with taller 104 dp tiles and larger pen silhouettes, giving a slimmer, taller panel on wide screens and phones alike.
- Made each pen tile a perfect square (width-driven aspect ratio instead of a fixed height, so every row aligns) and hard-limited the colour field to seven swatches in one responsive single row regardless of whether the toolbar shows fewer or more than seven colours.

### Pixel paint reference images

- Added **floating reference image** support in the pixel-paint editor: choose **Reference images → Open floating reference image…** from the paint toolbar to place a picked image in a floating window over the canvas. Drag its header to move it anywhere, drag the bottom-right corner to resize it while preserving aspect ratio, and close it from its header or hide/show/replace/remove it from the Reference images menu. The image, window position and size persist in paint preferences/app storage across sessions, and touches on the window never draw on the artwork.
- Added **background reference image** support: choose **Reference images → Add background reference image…** to fit and centre a picked image as a dedicated bottom reference layer above any solid paper background. The layer is tagged **Reference** in the layer list (so it can be hidden, faded or deleted), is undoable, is saved inside `.pnote`/`.pcanva` paint layers with an additive `reference` flag, and is excluded from exports, share files, thumbnails, note/canvas rendering and read-only previews.
- Added image decoding with EXIF rotation and safe downsampling, English and Brazilian Portuguese strings, and layer-codec round-trip coverage for the reference flag.

### Pixel paint clipping mask and crop fixes

- Added the missing **Clipping mask** action to each paint layer's menu: it clips the layer to the alpha of the nearest unclipped layer below, shows a check when active and a "Clipping mask" tag on the row, and is disabled for the bottom layer with no layer beneath to clip to.
- Fixed **Crop layer to selection** so it copies tiles through the undo capture before clearing pixels, records one undoable edit, refreshes the layer revision/canvas and clears the selection after cropping.

### Stroke tool settings popup crash fix

- Fixed the crash when opening the settings popup for a pen, dashed pen, calligraphy pen, speed pen, taper pen or highlighter. The Expand range switch was accidentally added to the already-frozen menu group list from inside a group lambda, throwing `UnsupportedOperationException` during composition; it is now added as a proper sibling menu group, so all six stroke tool popups open and edit width normally.

### Pixel paint colour palette presets

- Added **colour palettes** to the pixel-paint toolbar: the active palette's colours appear inline as a row of one-tap swatches beside the palette button, with the selected colour ringed, so multiple colours are available without reopening the picker.
- Added **11 predefined palettes**: Essentials (default), Rainbow, Pastel, Earth tones, Neon, Skin tones, Watercolour, Vintage, Ocean, Grayscale and Sunset.
- Added a palette manager to select any preset/custom palette, **create a new palette** starting from the current colour, **duplicate** built-ins, **edit** custom palettes (rename, recolour any swatch via the colour picker, remove swatches, add the current paint colour), and delete custom palettes. Custom palettes and the active palette id persist in paint preferences through a compact pure-Kotlin codec; deleting the active palette falls back to Essentials. Added English and Brazilian Portuguese strings and palette preset/codec tests.

### Painting custom canvas size, DPI, colour profiles and background

- **New Painting** custom canvas now accepts **mm, cm, in or px**, converts between units through DPI, and validates that the resulting canvas fits the 1–8192 px engine limit; the chosen unit, dimensions and DPI are remembered for the next painting.
- Added an editable **DPI** field with 72 / 150 / 300 / 600 presets (1–9999 range). DPI scales physical paper presets and physical custom sizes, leaves pixel presets fixed, and is stored on the painting (`paint_dpi`) and canvas document.
- Added an **RGB / CMYK colour profile** picker on the creation page. RGB profiles include Display P3, sRGB IEC61966-2.1, the sRGB v4 ICC Appearance/Preference/Preference Display Class profiles and Adobe RGB (1998); CMYK profiles include ProCraft-style Generic CMYK, U.S. Web Coated (SWOP) v2, Coated FOGRA39, GRACoL 2006 Coated and Japan Color 2001 Coated. The selection persists in painting metadata (`paint_profile`).
- Added **canvas background** colour swatches and a **Show background** switch. A hidden background previews as transparent checkerboard in the creation sheet, keeps the background layer hidden, and exports with alpha in PNG/WebP/SVG (other formats flatten onto white as before).
- Added backward-compatible `paint_dpi` / `paint_profile` manifest fields in both paint codecs, clone/insert copying, English and Brazilian Portuguese strings, and unit tests for units, DPI, profiles and metadata persistence.

### Pixel paint selection, clipping and transforms

- Added multi-shape **selection modes** (New, Add, Subtract, Intersect), plus **Select all** and **Invert**, so multiple areas can be selected together or clipped/cut against one another; rectangle and lasso shapes can be combined.
- Added selection actions to cut or copy selected pixels to a **new layer above** (bringing selected art to the front), **crop the active layer to the selection**, and clear/deselect. Layer **Clipping masks** now actually clip the masked layer to the alpha of the nearest unclipped layer below, in the editor, thumbnails and exported/share output.
- Expanded selection transforms: rotate left/right 90°, rotate 180°, flip horizontally/vertically, scale up/down, and align left/center/right/top/middle/bottom against the canvas, alongside pinch move/scale/rotate. Fixed lifted-selection placement and added outline tracking through transforms.

### Pixel paint palm rejection toggle

- Added a **palm rejection toggle** to the pixel-paint toolbar: with it off, both stylus and fingers draw; with it on, only the stylus/eraser pen draws and finger/palm touches are rejected, while two-finger pan/zoom remains available. The stylus pointer is tracked independently of palm/finger contacts, so a resting palm touching first can no longer block or interrupt a stylus stroke. Preference persists in paint settings, with English and Brazilian Portuguese labels.

### Painting Share as, embedded metadata and ink signatures

- Added a **Share as** button to the pixel-paint toolbar opening an export sheet with eight formats: **PNG, JPEG, WebP lossless, WebP lossy, PDF, TIFF, SVG and BMP**. Each can be sent through Android's share sheet (Save/Share actions); files are written to the FileProvider-backed share cache with format-appropriate extensions and MIME types.
- The Share as sheet asks whether to **embed metadata** (default on) and collects title, author and copyright fields, adding the app version and creation time automatically. Metadata is written in each format's standard fields: PNG `iTXt` chunks, JPEG EXIF APP1, WebP `VP8X` + `EXIF` chunk, PDF document information/XMP, TIFF IFD tags, SVG RDF/Dublin Core metadata; BMP carries no standard text metadata and says so in the sheet.
- Added a stored **handwritten ink signature**: a dedicated capture canvas records stylus/finger strokes with pressure, keeps the signature privately on-device, and lets the user edit or remove it. From Share as the user can place it (if wanted) in one of six positions and three sizes; it is rendered as pressure-varied ink into the exported image only, never into editable paint layers or the painting's own thumbnail.
- Export rendering flattens visible paint layers only (references stay hidden), caps the long edge at 4096 px for memory safety, and uses pure-Kotlin PNG/JPEG/WebP/TIFF/SVG/BMP metadata and raw encoders covered by new unit tests, alongside a pure signature codec/placement test suite; added English and Brazilian Portuguese strings.

### Painting paper, orientation and drawing references

- **New Painting** now opens a full-screen setup matching New note without a cover (paintings are one page): a live paper preview, name, **Portrait/Landscape** orientation, and a broad paper size/shape menu covering every normal note size (A4, A5, Letter, Legal, Slide 16:9, Slide 4:3, Samsung Notes and custom millimetres) plus every ProCraft canvas preset (Screen, Square 2048 × 2048, 4K, Screen Size 2560 × 1600, 4 × 6 Photo, Paper 11 × 8.5 in and Comic 6 × 9.5 in), with extra common papers (A3, A6, B4, B5, Tabloid, Executive, Postcard) and a large 4096 × 4096 square.
- Added a gallery of **drawing reference page presets** with live thumbnails: Grid, Dot grid, Graph paper, Triangle grid, Hexagons, Diamond grid, Isometric grid, Isometric dots, One-point / Two-point / Three-point perspective, Polar grid, Golden ratio (Euler), Golden spiral, Semi-log paper, Log-log paper and Rule of thirds, plus None.
- References are non-destructive **on-screen guides only** and never become paint layers: they are omitted from saved layer pixels, painting thumbnails, note/canvas rendering, PDF/image exports and inserted copies. The paint toolbar now has an **eye button** (shown when the painting has a reference) to hide or show the guides, and the chosen preset and visibility state persist in `.pcanva` and `.pnote` paint metadata.
- Added English and Brazilian Portuguese strings and unit tests for every paper preset, reference geometry, metadata round-trips and reference exclusion from stored layer assets.

### Thickness tool

- Added a customisable **Thickness** toolbar item (beside the colour swatches by default, on both the note and canvas bars) with four editable presets (2, 4, 7 and 12 dp) and a follow toggle. Re-tapping the armed preset opens a slider to edit it; changing the armed preset applies it immediately when following.
- The follow toggle makes thickness-bearing tools (pens, highlighter, eraser and shape) share the armed preset while the per-tool thickness sliders show that they are following. Long-press the follow button to choose which tool groups follow (pen family, highlighter, eraser, shape).
- Thickness presets can be dragged off the toolbar onto a line/item or onto the current selection to restyle its stroke width as one undo step on both paged notes and infinite canvases, with a pill preview while dragging and rectangle preview over a selection. Fills and text/markups are ignored.
- Thickness presets, active preset, follow flag and follow set persist in settings (including settings backups) with defaults for existing users; no file-format or codec changes were made. Added English and Brazilian Portuguese strings and settings/toolbar layout tests.

### Samsung Notes import/export polish

- Typed Samsung Notes whose content lives only in `note.note` (with no `.page` records) now import instead of being rejected: the body becomes editable flowing text and the note metadata's dimensions seed the pages. Import preserves per-character colour, highlight, bold, italic, underline and strike on page text boxes and flow text, plus paragraph alignment, indent, list/checkbox and heading attributes.
- Export now writes the document's flow text into `note.note`'s body with its run styles and paragraph attributes, and exports rich text boxes with per-run styles and per-paragraph alignment, so typed notes and formatted boxes round-trip through Samsung Notes. The standard `note.note` header is parsed directly first (O(1) fast path) with the older-size fallback scan retained only for unusual writers.
- Voice memos now resolve missing media IDs/names/durations from note metadata, prefer the probed container duration when available (falling back to Samsung's `mm:ss` label), match replay sync IDs without duplicating pills, and still skip unsupported or malformed items individually. No `.sdocx` format version changes; added synthetic tests covering typed-note flow, per-character spans, metadata voices and broken-page isolation.

### Pixel painting

- Rebuilt the paint brush picker as a **ProCraft-style Brush Library modal** and restyled it with the app's shared dialog design system (the same `SheetDialog` sheet, panel cards, chips, segmented tabs and footer buttons as the encrypted-folder dialog): a horizontally scrolling brush-set chip bar, themed brush cards with live previews, a **Settings** tab for size, opacity, stabilization, pressure and mirror controls, and a Done footer button.
- Added the full ProCraft brush-name catalogue (598 brushes across the 38 sets, including all Pencils, Sketching, Charcoals, Pastels and Legacy pencils), each mapped deterministically to an equivalent native paint-engine preset; old saved brush names remain compatible via aliases.
- Stylus side-button presses now **toggle the eraser** in the pixel-paint editor (and pressing it again returns to the previous paint tool), across touch button state, hover/generic-motion and Bluetooth/USI stylus key reports, deduplicated so pens that report a press twice toggle only once.
- Reworked pixel-paint **Smudge** to carry real pixels (colour and alpha, so pencil grain, charcoal speckle, soft airbrush falloff and translucent inks survive) as a per-mirror pickup patch, following the selected brush's own softness/texture/pressure instead of flattening strokes into thick opaque circular dabs. Alpha is capped to the carried source ink so repeated dabs never turn a textured stroke into solid ballpoint ink, and smudging starts on blank paper without erasing.
- Added a brush-size slider to the pixel-paint toolbar and a live circle outline preview on the canvas showing the exact brush diameter at the current zoom while the size is adjusted (also shown when using the brush settings sliders).
- Added **Insert pixel paint** to the Insert menu of both notes and infinite canvases: it opens the in-app folder/search picker filtered to standalone pixel paintings (`.pcanva` files holding a paint item), copies the layers, and places the painting as an editable `PaintItem` on the current page or canvas.
- Reworked brush rendering so pressure and media texture actually read on strokes: dry media (Pencil, Charcoal, Chalk, Dry Brush) now paints through a world-anchored paper-grain shader with butt-joined segments so overlaps reinforce the same grain instead of filling it solid; soft brushes stamp with spaced accumulation and pressure-aware flow/alpha; single taps still produce one detailed textured dot.
- Added a **Pan** tool to the paint toolbar: with it armed, one-finger drags pan the canvas and two-finger gestures zoom without laying down unintended points.
- Redesigned the brush popup into a compact, comfortable picker with small category chips, a single horizontal row of brush swatches with live tapered previews, and tight inline sliders for size, opacity, stabilization, pressure responsiveness and symmetry.
- Clipped the paint canvas (both the Compose interop bounds and the native `onDraw`) to its own viewport so zoomed/panned strokes and selection outlines can no longer draw over the paint toolbar or other overlays.
- Added a pixel-by-pixel painting editor accessible from the explorer's **New Painting** action (screen, 2048×2048 or 4096×4096). Paintings are stored as normal `.pcanva` bundles holding one `paint` item with a white background layer and transparent ink layer; no new `.spkp` container or third-party engine is introduced, and existing `.pnote`/`.pcanva` readers remain compatible.
- Added brushes (Round Pen, Ink Pen, Soft Round, Marker, Airbrush, Pencil, Charcoal, Chalk, Flat Brush, Dry Brush, Splatter) with size, opacity, stabilization, pressure and live previews, smudge, soft/hard eraser, bucket fill, colour picker, shapes from the existing shape picker, hold-to-snap shape recognition, and rectangle/lasso selection with move, scale and rotate. Shape previews and selection marching-ants overlay draw over the canvas while editing.
- Added full layer management inside the painting editor: add, rename, show/hide, opacity, blend modes, alpha lock, duplicate, merge down, clear, flip horizontally/vertically, reorder and delete, with thumbnails and complete undo/redo for pixel operations and layer edits.
- Performance/security: the engine uses sparse 512 px ARGB tiles with copy-on-write tile swaps for undo (O(touched tiles), sparse memory for blank layers), viewport tile culling, compressed full-resolution PNG layer assets streamed through the existing `.pcanva` asset pipeline, capped dimensions/layer count and validated asset names; painting edits autosave 1.2 s after the last change and also save on close.
- Added English and Brazilian Portuguese strings, `paint` item codec support in both native formats, and unit tests for round-trip layers, metadata, compatibility and malformed input rejection.

### Ink layers

- Added user-controlled ink layers to both paged notes (`.pnote`) and infinite canvases (`.pcanva`): create, rename, activate, show/hide, lock/unlock, reorder, duplicate, merge with another layer (when visibility/lock state matches), delete (with confirmation and undo), and move the current selection to another layer.
- Layers are document-wide with stable integer IDs; items keep a flat z-ordered list grouped by layer, so existing selection, eraser, export and render caches keep working. Tape and audio recordings stay above every layer; page paper images always remain at the bottom and visible.
- Hidden layers are skipped in canvas rendering, paged ink caches/live highlighters, hit-testing and selection, erasing, thumbnails, and PDF/`.sdocx` exports. Locked or hidden layers block creating/editing and explain why; opening an unlocked visible layer allows drawing again.
- Added a **Layers** toolbar item (in the Styles group on the paged bar and the canvas bar): notes open the new **Layers** side-panel tab, while canvases open a themed layer-manager sheet. All layer changes and layer moves are one undoable step.
- Layer data is stored in the existing `.pnote`/`.pcanva` manifests as optional `"layers"` / `"active_layer"` keys and an item `"layer"` key only when non-zero; default single-layer files stay byte-identical for older readers. The default single-layer path keeps the constant-time fast path, with no per-frame cost added.
- Added English and Brazilian Portuguese layer strings and unit tests for the layer stack, codecs and backward compatibility.

### Calendar upgrade and persistent file identities

- Restyled the Calendar/Dashboard around the app's panel design system (the same sheets, cards, fields and chips as dialogs): header with date subtitle, grouped summary strip, polished Quick add card with inline dictation and a large add button, segmented view switch, panel chips for filters, a rounded detailed month grid with task dots/counts and modern circular add buttons tucked in each day's corner, comfortable day/empty cards, metadata that wraps cleanly in task cards, and a SheetDialog composer with themed fields and buttons.
- Redesigned the **Calendar** screen (renamed from Dashboard & Calendar in the sidebar, header and context-sheet button): compact summary strip, primary New task / New todo list actions, a polished month grid with task chips and quick-add, a selected-day header and task cards, a separate **No due date** section, unscheduled task visibility, and empty-day affordances. Tasks and checklists can be edited and deleted from the Calendar, the current-context sheet, the floating task pane and the note metadata dialog.
- Added persistent unique file IDs for every file and folder: generated IDs are embedded in `.pnote`/`.pcanva` manifests (`file_id`) and tracked in per-folder `.xnote/ids.json` sidecars that reconcile by name+fingerprint, follow renames/moves, keep folder self IDs, and mint fresh IDs for replacements so a recreated same-name file never inherits tasks, links, graph edges, metadata, colours or shares. A process-wide lookup index is persisted for non-vault files (vault identities stay in RAM only).
- Moved note links (`target_id`), the link index and graph (schema v3), task links (with legacy URI migration), metadata/colour sidecar keys, text-anchored note links, notification task links and companion sharing grants to unique file IDs; the link/graph UI resolves display names and openable URIs from IDs, and companion sharing policy depends purely on IDs (legacy URI grants migrate automatically). Added tests for reconciliation, codec round-trips and link target IDs.

### Task manager, dashboard, calendar and reminders

- Widened the New task / New to-do list composer and replaced date and time typing with calendar and clock pickers, keeping action/preset labels on single lines and aligned across the dialog.
- Added a local-first **Dashboard & Calendar** sidebar screen with day/week agenda views, priority badges/colours, tags, filters (All, Calendar-Synced, Local Rich Tasks, By Priority), date/time selection, voice-enabled quick-add and composer, and an interactive flow/dependency graph linking tasks to dates, notes, files and external links.
- Added dual-scope tasks synced bidirectionally: global/agenda tasks and file-level TODOs stored in note metadata sidecars (never in the note body), injected when linked from the Dashboard and reflected back on edit/toggle/delete. Sharing/exporting a note with attached TODOs prompts Include (Markdown/LaTeX appendix or `todos.json` in `.pnote`/`.sdocx` bundles) or Strip. Encrypted-folder tasks stay encrypted and hidden while locked, with encrypted atomic `CREATE`/`UPDATE`/`DELETE`/`TOGGLE_COMPLETE` queue drained on unlock.
- Added indexed Room storage (task_id, note_id, due timestamp) for O(log N) date-range/file lookups without scanning note files; task backups export/import in Preferences → Device beside settings backup (JSON or password-encrypted PBKDF2/AES-GCM archive with conflict-safe merge), tasks included in settings ZIP backups.
- Added opt-in (disabled by default) two-way **Google Calendar** sync with OAuth 2.0 (own credentials or Drive fallback, `calendar.events` scope), dynamic composer toggle hiding incompatible rich fields, one Google event per actionable task/checkbox, `syncToken` incremental sync, stored `google_event_id`/etag/`last_synced_at`, and strict **Google wins** conflict resolution.
- Added customizable **Current context TODOs** tab-bar action (bottom sheet listing current note TODOs then today's Dashboard TODOs) with dictation.
- Added opt-in **Background Sync & Alarms** (off = zero drain): exact AlarmManager reminders with custom sound and Done/Snooze/Open linked note actions, boot reschedule, periodic WorkManager sync; task preferences for background/sound/Google Calendar.
- Added policy-gated LLM task tools `create_calendar_event`, `create_rich_todo`, `query_todos`, `update_todo_status`; updated docs/privacy/security/licensing (WorkManager) and added unit tests for task models, backup merging and encrypted backups.

### On-device speech to text

- Live dictation now uses Android's system speech recognizer by default for fast streaming partial results without requiring any downloaded model; Whisper remains the offline fallback and powers long recording transcripts. The Preferences → OCR → Speech section can switch back to on-device dictation, pick an explicit speech language (or auto), and still download/delete the optional Whisper Tiny model.
- Removed the heavy periodic Whisper inference that ran while dictating; system dictation streams partials directly, and local fallback transcribes once on stop. Long audio transcription uses weighted multi-chunk language voting so a noisy first chunk no longer locks the wrong language for the whole recording.
- Hardened local Whisper decoding: degenerate token loops are detected and trimmed early (with one mild-temperature retry instead of emitting repeated garbage), and the detected language is locked only after enough voiced audio so a short noise burst cannot force the wrong language for the rest of the recording.
- Added fully local **speech-to-plain-text dictation** with microphone buttons in the paged text format bar (Markdown flow and rich text boxes), the text style bar (canvas/note text boxes and labels), and the LLM chat prompt. Optional **Whisper Tiny** (quantized ONNX encoder/merged decoder plus vocabulary, ~42 MB) downloads on demand from a pinned `Xenova/whisper-tiny` Hugging Face revision with exact-size + SHA-256 verification and runs entirely on-device with the bundled ONNX Runtime; temporary dictation PCM under `cache/dictation/` is deleted immediately after conversion, cancellation, failure, or app stop.
- Preserved the existing **Record audio** feature unchanged (permanent audio in the note, original playback and stroke-time sync untouched) and added local transcription for stored recordings and attached audio: **Transcribe** in the audio selection actions and player panel decodes the file on the fly and opens a draggable/resizable floating **Transcript** pane that renders Markdown and offers **Copy transcript**, **Place in canvas as Markdown** (native rich flow text on new pages, adding as many pages as needed for paged notes; native Markdown text box on infinite canvas), and **Transcribe again**.
- Added **Preferences → OCR → Speech to text** model download/delete controls and a download prompt when dictating/transcribing without the model; opted ONNX Runtime telemetry out at app startup; added licence entries and English and Brazilian Portuguese strings, wiki documentation, privacy/security policy updates, and unit tests for the model manifest, log-mel feature extractor, token decoding, and dictation text handling.

### Tables, OCR, and data workflows

- Table cell text now carries its own colour per cell: handwriting converted to text draws in the colour of the strokes that produced it, while text entered with the keyboard defaults to white. Colours follow structural row/column edits, undo/redo, copying, `.pnote` serialization and companion sync.
- Fixed inline table-cell editing: the edited cell's baked text is now correctly hidden for every grid position (not only diagonal cells), and the live keyboard field is right-aligned in place, so text is never duplicated to the left. Stylus taps in a cell now write ink (e.g. the dot in `(0.5)`) instead of opening the editor; finger taps still enter cell edit mode.
- Added solid, theme-derived table styling (`TableVisualLook`) shared by native canvas/page tables and flow tables, with opaque surface/header/band shades and accent frames/separators instead of transparent alternating rows.
- Unified table-cell presentation: numeric cells right-align consistently, shrink to fit long decimals, and show clean spreadsheet-style `#` overflow marks instead of ellipses or clipped glyphs; table dialogs show a live solid-surface preview.
- Added inline table-cell editing, row/column add/delete/reorder/resize controls, per-row/column styling, CSV/LaTeX/Markdown copy-out, and Data lab/Matrix hand-off.
- Added fast plain-text table-cell OCR (numeric-first, fractions normalised to `a/b`) with automatic post-stroke conversion and manual **Read table cells**; consumed ink is replaced atomically as one undoable edit.
- Added Matrix result placement as native tables, numbers, and labelled LU/SVD/eigen/QR bundle parts, including the `math_matrix_insert_result` VLM tool.
- Added selectable handwritten-math recognition in Preferences → OCR: **TexTeller 3.0** (default), **pix2text-mfr 1.5**, and **PP-FormulaNet-L 1.0** on-device ONNX models downloaded on demand from pinned `Sponka-Math-Models` GitHub Releases with exact-size + SHA-256 verification and offline inference, or a **Custom LLM API** (OpenAI-compatible URL/model/prompt/key with a sample Test button and AndroidKeyStore-encrypted key storage). Existing pix2text downloads migrate to the new model folder; the built-in structural pass remains the fallback.

### Python Notebook and Compute Manager

- Added the full on-demand Jupyter-style Python Notebook: code and Markdown cells, `In [n]`/`Out [n]`, stdout/stderr/traceback, SymPy LaTeX, Polars/NumPy table previews, headless Matplotlib Agg plots, Pillow images, line magics, variable inspector, and sandbox files.
- Opening the Python tab now registers the session and restores files without starting CPython; the engine boots only on **Start engine** or an approved VLM Python call. Added Start/Stop engine, Power/Stop engine, per-note/instance isolated kernel sessions/sandboxes, background execution with a Stop notification, idle auto-reclaim, and the Compute Manager badge/sheet.
- Added native insertion of Python outputs into notes/canvases as editable Markdown text, formulas, tables/arrays/matrices/tensors, and resizable images.
- Added Jupyter `.ipynb` import and export in the Python pane: bounded nbformat 4 parsing, code/Markdown/raw cells, execution counts, stdout/stderr, errors/tracebacks, and text/LaTeX/Markdown/table/image outputs, preserving repaired table metadata via `metadata.xnotes`; export uses a sanitized note-title filename and neither action starts the engine or embeds sandbox files.
- Added the curated pure-Python package manager (search, Installed/Updates, refresh, install/update/uninstall) with HTTPS-only allowlisted PyPI hosts, `py3-none-any` per-wheel checks, SHA-256 verification, archive/size/path/native-extension rejection, transactional staged install, dependency allowlisting, and live module reload.
- Added the bundled **`manim`** Python package (`app/src/main/python/manim.py`, `xnotes-manim-compat-1`) **installed by default** as a read-only bundled entry (not merely a trusted Packages download): a pure-Python Manim-compatible animation layer covering common 2D mobjects/shapes, Text/MathTex, Axes/NumberPlane/FunctionGraph, ValueTracker, Create/Write/Fade/Transform/ReplacementTransform/`.animate`/group/succession animations, and Scene rendering via the bundled Matplotlib/Pillow stack to PNG + animated GIF inside the sandbox with notebook frame preview. Updated Package manager UI metadata, README, wiki and tutorial strings.
- Fixed Python Notebook errors `ModuleNotFoundError: No module named 'manim_physics'` and `ImportError: Import of 'subprocess' is blocked in the notebook sandbox`. Added the bundled **`manim-physics`** package (`app/src/main/python/manim_physics.py`, `xnotes-manim-physics-compat-1`, import `manim_physics`, installed by default as read-only) implementing a pure-Python compatibility layer for common upstream APIs: `Charge`, `ElectricField`, `Wire`, `MagneticField`, `Lens`, `Ray`/`snell`/`antisnell`/`intersection`, `RadialWave`/`LinearWave`/`StandingWave`, `Pendulum`/`MultiPendulum`, `Space`/`SpaceScene`, `get_shape` and `get_angle`, without pymunk/shapely/native dependencies. Allowed `import subprocess` in cells while strengthening the process guard: `subprocess.Popen`/`run`/`call`/`check_call`/`check_output`/`getoutput`/`getstatusoutput`, `os` and `posix` `system`/`popen`/`fork`/`forkpty`/`exec*`/`spawn*`/`posix_spawn*`, `_posixsubprocess.fork_exec`, `multiprocessing`, `pty`, `ctypes`/`cffi`, direct `posix`/`_posixsubprocess` imports and process audit events remain blocked with `PermissionError`. Updated Package manager metadata, README, wiki and tutorial strings.
- Made LLM/VLM Ask-policy approval prompts activity-wide and mandatory: background chats keep running when the floating chat pane is hidden or another tab is active, their pending approval dialogs now surface on screen at the app root, multiple requests queue one prompt at a time, and the dialog cannot be dismissed by tapping outside, pressing Back, changing chat visibility, or waiting (no 180-second timeout) — only explicit Deny or Allow answers it.
- Allowed controlled outbound internet access from Python Notebook cells (including Math Studio instances) so code can download online images/data or call public APIs into its session sandbox with `urllib`, `http.client`, optional allowlisted `requests`/`httpx`, or `socket.create_connection`. Enforced a strict network policy via a Python audit hook and socket wrappers: HTTPS over TCP port 443 to public-unicast IPv4/IPv6 addresses only; verified TLS using Chaquopy's bundled CA bundle; guarded hostname resolution/validation; rejection of client SSL contexts with certificate/hostname verification disabled; and `PermissionError` for plain HTTP/other ports, loopback/private/LAN/CGNAT/link-local/multicast/reserved/site-local/scoped/IPv6-transition addresses, UDP/raw/datagram sockets, `bind`/`listen`/`accept`, `sendto`/`sendmsg`, direct `_socket` hostname connects and external `AF_UNIX` connects/binds (local `AF_UNIX` socketpairs remain for in-process asyncio). Downloads still land only in the sandbox under the existing snapshot limits; updated English/Brazilian Portuguese/Chinese tutorial text, README, PRIVACY, SECURITY and in-app wiki.
- Fixed Python cells in Math Studio instances and notes failing with `PermissionError: Access denied` when importing bundled scientific packages (NumPy, SciPy, SymPy, Matplotlib, Pillow): Chaquopy's AssetFinder importer now receives bounded read/write access to AssetFinder assets, and pure-Python stdlib frames loaded from `.imy` archives are recognised by their imported module origin instead of virtual relative filenames, while user cells remain restricted to their sandbox and blocked modules/processes.

### Math Studio and LLM/VLM automation

- Isolated every Math Studio instance workspace from the note's main workspace and from other instances, including private Python kernels/sandboxes; restored the saved pane and pending tutorial/animation requests synchronously before first composition.
- Added 39 policy-gated LLM/VLM Math Studio tools spanning Calculator, Solver, 2D/3D graphs, Fields, Calculus, Symbolic, Units, Data lab, Matrix, Python Notebook, catalogue search, tab switching, and instance management.
- Added **Preferences → VLM policies** with per-tool **Allow / Ask / Deny** choices (default Ask); the wide approval dialog shows the pane/tool/description, bounded argument JSON, and separate syntax-coloured, copyable Python code before execution. Denied tools return an explicit refusal to the model.
- LLM Math Studio work now defaults to creating a new descriptively named Math Studio instance button on the active note/canvas, saves all calculations/graphs/matrices/data/Python cells and outputs in that instance and the note, reuses it for related calls in the request, avoids overlapping buttons, and supports `instance_id`/`instance_name` targeting, `math_studio_create_instance`, `math_studio_list_instances`, and explicit `note` targeting.
- Fixed chat rendering: WebView height follows CSS pixels and re-measures after load/resize so responses do not collapse; inline/block equations support `$...$`, `$$...$$`, `\(...\)`, and `\[...\]`, match body-text size via display density, and scale wide equations to fit; fenced code blocks show language labels, syntax colours, copy buttons, horizontal scrolling, and a capped 360 dp vertical scroll so long code cannot cover prose.
- Completed the floating multi-chat pane with draggable/resizable geometry, per-document chat lists, persistent session chats across tab switches, background replies/AI naming, page attachments (more than five pages as one PDF), token-saving RAG/lazy `read_note`/rolling summaries/image extraction/prompt caching, language-matched replies, and rich Markdown/LaTeX/code display.

### Navigation, sync, Cast, UI, and ink

- Added shared Back navigation across self note links and PDF clickable links, self note-link coordinate picking, long-press insertion anchoring to the requested page, layered note-link cards, clickable links on infinite-canvas items, and a rebuildable/self-healing link graph and fast keyword search index.
- Added Nextcloud, Filen, Dropbox, and WebDAV cloud sync alongside Google Drive, sharing the Git-style three-way planner, `.xnote/syncignore`, conflict/delete prompts, queue/retry dashboard, explorer badges, format-2 opaque-vault handling, secure AndroidKeyStore credential storage, and per-provider no-backup state.
- Added encrypted-folder format 2 (AES-256-GCM contents + deterministic AES-256-GCM-SIV encrypted names with directory-binding AAD, zeroed plaintext work files, legacy format-1 reading) and signed/encrypted OpenPGP note exchange.
- Added local-network Cast with Page/Screen MJPEG modes, adaptive capture/quality, cached still pages, live stroke compositing for paged notes and infinite canvases, both-GL-layer canvas capture, and buffered no-delay streaming.
- Added persistent browser-style tabs and split panes, configurable tray/tab/selection bars, Sponka-style toolbar studio/live preview, pencilcase, zoom bar, read-only reading mode, complete Brazilian Portuguese UI, redesigned color picker/dialogs/sheets, light/dark theme and icon systems, Liquid glass chrome, rich flow Text Boxes, and expanded note/abstract/keyword metadata.
- Expanded ink and tools: speed/taper/dashed/calligraphy pens with stabilization/opacity/top-speed/smoothing, highlighter tips/intensity/background/round-square/expand-range, lasso eraser/grow-with-speed/erase filters/scribble erase, selection Size dialog/rotation snapping, new shape families and snapping, Pan modal, tape preview/patterns, screenshot region resize/move, Insert space/Omit options with marker show/hide/remove and persistence, and reading islands.

### Documentation, tutorial, and policies

- Rebuilt the in-app technical wiki into 12 English and Brazilian Portuguese pages (plus updated Chinese index and Math Studio) with new pages for tables/data, Python Notebook, LLM/VLM tools, architecture/file formats, and a consolidated "What's new since the last push" inventory; expanded every existing page for technical users.
- Expanded the interactive tutorial with hands-on table drawing, Matrix result placement, Python Notebook (including dormant engine/Start engine), named Math Studio instances, LLM tools, VLM policy preferences, and LLM chat history/context/tools/rich replies.
- Updated README, PRIVACY, SECURITY, and this changelog for the new features, Python runtime/package data flows and limits, VLM policy/approval/code execution, Cast live strokes, and `python_notes/` backup exclusions.
- Bumped version to `1.0.04` (version code `109`).

## 1.0.03 — 2026-12-24

Version code: `108`

### Built-in app icons

- Added nine built-in atom launcher icons — **Blue**, **Green**, **Inverse**, **Orange**, **Pink**, **Purple**, **Red**, **Solid**, and **Yellow** — alongside **Classic** (polygon bear).
- Added `scripts/convert_icon_zips.py` to convert `assets/icons/*.zip` web favicon packs into Android adaptive, legacy, foreground, and monochrome resources using `rsvg-convert`.
- Removed custom icon import entirely, since Android only permits manifest activity aliases to replace the app-drawer icon.
- Removed all old X-shaped xnotes launcher icon assets, unused logo/loader assets, and retired picker entries; legacy launcher aliases remain as migration shims drawing Classic.

### Tutorial and in-app Wiki

- Rebuilt the interactive tutorial as a modal, UI-highlighting guided walkthrough covering Home and note tiles, note tile `⋮` and long-press menus, the practice note and its toolbar, the page long-press menu, the Preferences sheet and categories, and About → Wiki.
- The tutorial now starts immediately after first-run setup or skip, restores temporary preferences, and discards the practice note when finished.
- Expanded the About → Wiki Markdown documentation, including complete Math Studio command/method references, feature guides, and Preferences documentation in English and Brazilian Portuguese.

### Fixes and settings

- Added all user-exportable preferences to settings backups while keeping notes, device-local state, credentials, and API keys excluded.
- Applied the saved defaults: dark theme, accent `#008DB7`, surface `#57718E`, Vibrant style, Soft corners, and seven default swatches.
- Disabled default colour inversion in dark mode.
- Improved LLM to Abstract with bounded representative page sampling, visible instructor/author name extraction, book/topic keywords, and interface-language output.
- Fixed Trace scan AI Tune recipe application, resilient parsing, and background model-role fallback.
- Made the Trace scan into strokes preview update live while dragging margin, rotation and filter sliders (and the scan page preview update live while dragging corners or brightness/contrast) by removing the debounce from the visible preview and coalescing rapid changes; only the heavier stroke-count estimate waits briefly after dragging stops.
- Fixed hold-to-snap straight-line start points during dwell drag on paged and infinite canvases.
- Fixed newly committed highlighter strokes vanishing after the live preview until the next zoom: the draw-side highlighter plan now refreshes when items are appended or repaired in place, without discarding in-flight cache builds.

### Documentation and tooling

- Documented fork-specific features, storage/security policies, release signing, and versioned update checks.
- Bumped version to `1.0.03` (version code `108`).
