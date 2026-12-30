# Architecture, file formats, and technical reference

This page is for developers, power users, and anyone auditing how Polars stores, indexes, renders, and syncs data. It summarizes the implementation-level model behind the UI.

## Application stack

| Area | Implementation |
| --- | --- |
| UI | Kotlin, Jetpack Compose, Material 3, Sponka-derived cards/sheets/dialogs |
| Platform | Android 8.0+ (API 26), `compileSdk`/`targetSdk` 36, `arm64-v8a` only |
| Build | Gradle 8.13, AGP 8.12.3, Kotlin 2.2.21, KSP; Docker toolchain optional |
| Native rendering | Vendored PDFium (`chromium/8076`) and tree-sitter 0.25.6 + grammars built with CMake (16 KB page alignment, reproducible flags) |
| PDF | PDFium JNI bridge for page rendering; PDFBox-Android for document/font/vector export work |
| OCR/ML | ML Kit Digital Ink Recognition (handwriting/text); ONNX Runtime 1.30.0 for optional on-device handwritten-maths models (TexTeller 3.0 default, pix2text-mfr 1.5, PP-FormulaNet-L 1.0) and optional on-device Whisper Tiny speech-to-text, or a user-configured custom LLM API |
| Python | Chaquopy 17.2.0 + CPython 3.10; NumPy 1.23.3, SciPy 1.8.1, SymPy 1.12.1, Matplotlib 3.6.0 (Agg), Pillow 11.0.0, bundled pure-Python Polars/Manim/Qiskit compatibility modules and Qiskit Aer-compatible statevector simulator |
| Crypto | Bouncy Castle 1.79 (`bcprov`, `bcpg`, `bcpkix`): Argon2id, AES-GCM, AES-GCM-SIV, OpenPGP Ed25519/Curve25519 |
| Local databases | SQLite/Room for companion devices/grants; SQLite for local LLM RAG index, note-link graph, and normalized keyword/name index |

## Document model and coordinates

- A document is either a paged **Note** (`Document` with ordered `Page`s) or an **InfiniteDocument** (flat item list, background, view/viewport, named waypoints, optional `mathStudioJson`).
- Page-space coordinates use authoring DPI 150: 1 pt = 150/72 px. Fonts, margins, table padding/line widths, formula rendering, and exports all share `AndroidText`/`TextMeasurer` so measuring and painting agree. A 13 pt body font renders at `13 × 150 / 72 ≈ 27.08` page pixels.
- Canvas items are in world/content coordinates; the viewport maps screen pixels to world coordinates with pan/zoom. Math Studio instance icons are stored as `MathStudioInstanceItem` (48 logical px in paged space; infinite insertion scales by current zoom to keep a readable on-screen size).
- Items are polymorphic `CanvasItem`s with `GeometrySnapshot`/undo commands: strokes (packed float samples relative to local origin), shapes, text boxes, flow tables, native tables, images (file-backed), audio, sticky notes, links, mark fields, Math Studio instances. Snapshots are cheap references for autosave and undo; geometry snapshots restore transforms.
- A pixel painting is a normal `.pcanva` bundle whose single top-level `paint` item carries `rect`, `paint_w`, `paint_h`, optional `angle`, and a `layers` array of `{id, name, visible, opacity, blend, asset, w, h}` metadata (plus optional `alpha_lock`, `clipped`, and `reference` flags); each layer's pixels are a standard stored PNG in `assets/image-NNN.png`, keeping the same streamed asset pipeline as images. Schema v2 records `w`/`h` so opening skips probing every layer PNG; v1 files without them still resolve dimensions during migration/materialisation. Dimensions are capped at 8192 and layers at 64, and asset references are validated on load. `CanvasCodec.looksLikePaint` detects this single-paint-item bundle from the manifest (reading only that entry on seekable channels) so the explorer opens it in the paint editor. The paint engine opens with fast 1024 px sampled previews refined in the background under a fixed preview-memory budget, loads 512 px tiles lazily in row-batched region decodes while zooming/editing (progressive tile-over-preview drawing with active-layer request priority), patches only dirty preview rectangles during live strokes, and saves by merging edited tiles over the untouched source PNG.
- Ink layers live in a shared `LayerStack` on both `Document` and `InfiniteDocument`: a document-wide list of `Layer(id, name, visible, locked)` plus `active`, with `CanvasItem.layer` naming each item's layer. Items remain in one flat z-ordered list grouped by layer order (paper images at rank -1, tape/audio layerless above multi-layer stacks), so existing caches and commands keep working; layer edits use `EditLayers`, `SetItemLayer` and composite order commands with full undo/redo.
- History commands cover edits, pages, styles, transforms, inserts, omissions, table/style previews, layers and text bursts. Undo/redo restores indices/identity consistently with selection and search caches.

## Note and canvas bundles

`.pnote` and `.pcanva` are ZIP containers. Every manifest is versioned (`format`, `version`, `writer`); the current schema is version 3, and `BundleMigrations` upgrades v1/v2 notes/canvases transparently on read while rejecting unknown newer versions instead of misreading them. Seekable files are read by jumping through the ZIP central directory to the manifest and stored assets (zero-copy channel transfers); pipes and encrypted folders use the buffered sequential fallback.

- `manifest.json` (deflated JSON) stores document metadata, pages/items or canvas items, flow content, styles, links, permissions/encryption flags, Math Studio JSON (`math_studio`), canvas background/waypoints, etc. Optional `layers` / `active_layer` keys and per-item `layer` keys are written only when the document is no longer on the default single layer, leaving default files byte-identical for older readers.
- `assets/` stores binary payloads referenced by manifest entries: images, embedded source PDFs, audio, recordings, and similar data. Assets are stored (not deflated) so unchanged media can be preserved byte-for-byte.
- Legacy `.xnote`/`.xcanvas` remain readable; unknown item kinds are skipped and missing fields fall back to defaults.
- Saving uses a temp encode/validate/replace strategy. Paged writes can splice only the changed `manifest.json` tail while preserving existing stored assets; small destructive rewrites keep a backup until the replacement validates. A corrupt/truncated/unreadable source is rejected before overwriting. If a PDF changed in another app, a conflict dialog asks which version to keep, and saved collisions fork safely instead of losing edits.
- Typical manifest item kinds include `stroke`, `shape`, `text`, `text_box`/flow, `table`, `image`, `audio`, `sticky`, `note_link`, `math_instance`, `markup`, and PDF/annotation entries. An audio item may carry an optional `transcript` string (schema v3): the completed on-device transcription is stored there in the note/canvas manifest and reused on later opens; `Transcribe again` replaces it. Clickable links (`link` fields/item maps) and note-link cards serialize as native fields; Math Studio instance `math_json` stores its private `MathStudioData` snapshot.

### Math Studio snapshot (`math_studio` / `math_json`)

`MathStudioData` serializes versioned JSON (`"v": 1`) with:

- `tab`: last selected `MathTab` enum name (`CALCULATOR`, `SOLVER`, `GRAPH_2D`, `GRAPH_3D`, `FIELDS`, `CALCULUS`, `DATA`, `MATRIX`, `PYTHON`, `SYMBOLIC`, `UNITS`, `CATALOG`).
- `calc`: input, result, angle, `ans` complex, history, variables.
- `solver`: input, op, variable, at/from/to/order/y0/method/odeMethod/samples/seed/title/result/detail/latex/insert/error.
- `plot2d`: mode, expressions, parametric curves, implicit list, complex expression, polar turns, domain, grid, animation.
- `plot3d`: mode, Cartesian/cylindrical/spherical/parametric/implicit lists, complex expression/component, domains, grid, resolution, orbit quaternion/zoom, lock-domain, animation.
- `fields`: mode, scalar/vector lists (2D/3D), ranges, centre, density, grid, level, path/surface probe settings, probe point, palette, colour-by-value, orbit, animation.
- `calc2`: calculus tool, inputs (expression, variable, at, order, bounds, method, ODE fields, root fields, series fields), title/result/detail/error.
- `sym`: expression, variable, at, order, title/result/detail/latex/error.
- `units`: category/from/to/value.
- `data`: series (`name`, color, visible, points/style/errors/fill/tangents/spline/fit/degree/smooth/window, x/y/xerr/yerr arrays capped 5,000), axes scales/powers/ticks/grid/palette/title/labels/tangent settings.
- `matrix`: input, selected index, fraction mode, entries (`name`, rows, cols, cells). Evaluation results are recomputed from expression/cells when needed.
- `python`: `PythonNotebookState.toJson()` (`v`, `allowBackground`, cells with code/kind/exec/stdout/stderr/error/traceback/duration/outputs, variables, sandbox files).

Restoring malformed/unknown fields falls back safely to defaults; restoring never starts Python. The selected pane and pending animation/request are applied synchronously before first composition so the saved pane does not flash Calculator. Math Studio instance `studioJson` travels in the item; a brand-new instance starts from null (fresh defaults), never from the note's main snapshot.

## Sidecars and local indexes

Inside the granted notes folder, `.xnote/` holds:

| Path | Purpose |
| --- | --- |
| `colors.json` | Per-item colour codes |
| `color-names.json` | User names for colour codes |
| `pins.json` | Pinned items |
| `metadata.json` | Per-note abstracts/keywords (`{"version":1,"notes":{...}}`; abstract ≤ 4,000 chars, ≤ 32 keywords ≤ 64 chars each) |
| `templates/` | Imported/bundled templates |
| `note-templates/` | Notes/canvases saved as reusable templates |
| `syncignore` | Gitignore-style sync exclusions (all sync providers) |
| `trash/` | Local Trash; excluded from sync |

App-private databases/caches (excluded from Android backup/device transfer):

- `llm_rag.db`: SQLite chunks/64-dim deterministic hashed embeddings, note metadata, cached image summaries.
- `note_links.db`: rebuildable note-link graph cache; repopulated when notes open or Graph rescans.
- `note_keywords.db`: normalized explorer keyword/name inverted index (terms, Unicode trigram map, posting lists) rebuilt from folder metadata sidecars when needed.
- `session*/`, `tab-sessions/`, `note_thumbs/`, `pdfsrc*`, `noteimg*`, `savetmp*`, `batchpdf*`, `pdfexport/`, `pdfcommit/`, `port*`, `recordings/`: temporary/plaintext working data, mirrored images, page cache, sessions; not backed up.
- `python_notes/`: engine config/cache, installed pure-Python packages, per-session sandbox working copies.
- `vaultwork/`: decrypted working copies for unlocked encrypted folders; zeroed/deleted on lock/close.
- `pgp/`: passphrase-wrapped private/public keys.
- `share/`, `companion_pins.json`, Room DB: companion TLS identity, pins, grants, journals.
- `noBackupFilesDir/sync*/`: provider sync records/logs/tokens; cloud credentials in `SecureBlob` prefs.
- `cacheDir/updates/`: downloaded update APKs.
- `latex_ai.xml`: per-profile LLM API keys only (LLM profile definitions and VLM tool policies live in ordinary `config/` preferences without keys).
- `math_llm_secure.xml`: custom handwritten-math LLM API key only, encrypted with AndroidKeyStore AES-256-GCM SecureBlob; custom math URL/model/prompt and the selected math model live in ordinary `config/` preferences without keys.
- `addons/math-ocr/models/<id>/`: downloaded on-device math model files (`texteller`, `pix2text-mfr`, or `pp-formulanet-l`) with their version marker; excluded from backup and deletable in Preferences.
- `addons/speech/whisper-tiny/`: optional on-device speech-to-text model (`encoder_model_quantized.onnx`, `decoder_model_merged_quantized.onnx`, `vocab.json`) with its version marker; excluded from backup and deletable in Preferences. `cache/dictation/dict-*.pcm` holds only transient dictation PCM and is deleted immediately after conversion/cancel/failure/app stop.
- `note_tabs_workspace.xml`, `companion.xml`, `config/`, `fonts/`, `templates/`, `stamps/`, `theme/`: only `config/`, imported asset dirs, and `zoombar.xml`/`pencilcase.xml` are allowlisted for Android backup.

See the repository `PRIVACY.md` and `SECURITY.md` for the authoritative data-flow and backup tables.

## Text, tables, formulas, and graphics pipelines

- **Flow layout:** `FlowLayout`/`FlowFrame`/`FlowPainter` lay out paragraphs (styles, lists, quotes/callouts, code, tables, inline formulas) into line boxes and fragments; cell contents inside flow tables are ordinary paragraphs tagged with cell positions (`CellIndex`), so caret/IME/selection/undo work uniformly. Layout runs off-thread for infinite canvases with revision rejection; text boxes rasterise into bounded bitmap quads at zoom density tiers.
- **Native tables:** `TableItem` stores geometry, cell text, column widths/row heights, look/style and per-cell overrides. `TableVisualLook.of(surface, accent)` derives opaque fills/separators; cell painting shrinks text to a minimum fit size then renders `#` overflow marks. Flow tables use `TableStyle` and `TableVisualLook` for matching surfaces/borders.
- **Maths rendering:** `MathRendering.formulaBitmap` uses a local maths engine (Android `StaticLayout`/bitmap or LaTeX renderer depending on path) to typeset formulas; the evaluator lives in `com.xnotes.math` (`ExpressionParser`, `Evaluator`, `MatrixCalc`, `Symbolic`, `Units`, etc.) and is pure Kotlin. Chat formulas convert density/available width to appropriate point size/scale.
- **Graph/field plots:** 2D/3D/fields/data/calculus exporters draw into bitmaps with theme series colours; Math Studio snapshots store model state rather than rendered bitmaps; insertion creates an image item with bytes saved into note assets.
- **PDF:** PDFium renders pages into bands; annotations are stored as app markups/items. Export builds a real PDF with vector ink (round-capped paths/translucent groups), selectable text, links, bookmarks, and embedded assets; multi-page exports use a foreground service and staged commit. PDFium link/text parsing is bounded to visible/tapped pages with coalescing/off-thread cache.
- **Caching:** paged layers cache full-width bands under a memory budget; eviction recycles surfaces/bands. Infinite canvas spatial grid indexes paint bounds for viewport culling; stroke geometry/tail caches and text meshes are reused across frames. Mipmapped/LOD stroke refinement runs after zoom settles. Desktop/Android memory pressure trims bitmap/SVG caches.

## Search, RAG, and links

- **Explorer keyword/name search:** normalized terms + Unicode trigrams + postings in `note_keywords.db`, incrementally updated from folder metadata; content sidecars remain authoritative and index rebuilds on cold start/restore.
- **Full-text search:** `SearchSession` covers note text, typed flow, annotations, metadata, keywords; paged and infinite search share highlighting/jump logic.
- **Note-link graph:** link metadata stored in notes; `note_links.db` is a cache with self-heal on note open and Graph rescan. External note IDs validate against known files; stale links/renames handled on index update.
- **LLM RAG:** local chunking/embeddings as described in [LLM chat and VLM Math Studio tools](llm-and-vlm-tools.md); vault notes excluded from on-disk indexes; queries retrieve top-K chunks plus metadata/selection/attachments.

## Python runtime and package manager internals

- `ComputeManager` owns a single `PythonRuntime` (Chaquopy), a scheduler/queue, sessions (`KernelSessionState`: key, title, sessionId, status, allowBackground, generation, sandboxPath), engine info (`PythonEngineInfo`: state, version, implementation, module count, RAM, error), and foreground service hooks for background cells. `register`, `submitCell`, `cancelTasks`, `restartSession`, `shutdownSession`, `shutdownAll`, `startEngine` coordinate execution and UI badges.
- `xnotes_kernel.py` creates `_SESSIONS[session_id]` with namespace dict, execution counter, working directory, and last output list. `execute(session_id, code, sandbox_path)` restores config/cache/package paths, redirects stdout/stderr, runs compiled code in the session namespace, captures the final expression, and converts values to outputs: `text`, `latex` (SymPy), `markdown` (Rich/Markdown), `table` (Polars/DataFrame/NumPy/list/dict/tuple with caps), `image` (Matplotlib figures saved to PNG, Pillow images), `error`, plus variable summaries. Max output caps: 60,000 chars text, 50 table rows, 32 columns, 16 outputs, 80 variables.
- User-code file calls pass through guarded wrappers (`open`, `os`, path checks) while original functions remain available internally; cancellation injects `KeyboardInterrupt` into the execution thread via `ctypes`; heap trimming calls libc `malloc_trim` where available.
- `PythonPackageManager` uses mutex-serialized operations, allowlists, PyPI JSON metadata (6 h cache), HTTPS host checks, SHA-256 verification, wheel inspection/extraction to staging, transactional commit, `installed.json`, and live `sys.path` reload.
- Model-driven Python tools call the same `ComputeManager` with target session key, sandbox path, 180-second wait, and output placement callbacks; no separate sandbox is created for tools.

## Sync architecture

- Providers share a Git-style three-way planner (`Syncer`/`Planner`) comparing local, remote, and per-path last-agreed records (`SyncStore`), with content hash/size/mtime views and explicit conflict/delete resolution. Provider adapters implement listing/upload/download/delete/metadata for Drive, Nextcloud/WebDAV, Filen, and Dropbox. Sync records/logs live under `noBackupFilesDir/sync*/`.
- `.xnote/syncignore` is Gitignore-style (anchors, `*`, `**`, `?`, character classes, negation, trailing slash). Don't sync toggles edit it. Sidecars merge entry by entry where safe.
- Format-2 encrypted folders are opaque `.xnotes-vault` marker + `xf.*` files / `xd.*` dirs; sync moves bytes and suffix tokens without keys, including while locked, and deletions avoid plaintext Trash names. Format-1 vaults retain plaintext names; contents still encrypted.
- Companion live sync (`ShareServer`/`CompanionService`/Room) uses mutual TLS, RSA-2048 self-signed certs pinned by SHA-256 fingerprint, 6-digit pairing, framed JSON ops with sequence/heartbeat/backoff, per-file grants and approval for create/delete, host-authoritative version journals, temp+rename commits, and stale-version `resync`. See `docs/share-sync.md` for the dormant HTTP snapshot core and protocol details.
- Local Cast runs a separate plain HTTP/MJPEG server bound to the LAN address while enabled; see [Sync, security, backups, and updates](sync-security.md).

## Build, release, and security boundaries

- **Offline verification:** `./gradlew :app:testDebugUnitTest :app:assembleRelease --offline --console=plain` reuses Gradle/pip caches; host JVM tests cover crypto/sync/math/LLM/Python model/package validation/parsers/UI logic.
- **Signing/release:** release signing reads untracked `keystore.properties`; official builds come only from the GitHub Actions release workflow (Dockerized pinned toolchain, in-process Kotlin compile, tests, release assembly, `apksigner` verification) on `v*` tags or mainline `app/build.gradle.kts` changes for versionCode-only refreshes. The certificate SHA-256 fingerprint and signing rules are in the repo `SECURITY.md`.
- **Update check:** `api.github.com/repos/ResendeGHF/polars-notes/releases/latest`; compares numeric versionName then advertised versionCode (`Version code: <N>`), downloads first `.apk` capped 300 MiB, validates package/versionCode, and invokes Android package installer through `FileProvider`. Android enforces signer continuity.
- **Vault crypto:** Argon2id (bounded memory/iterations/lanes) wraps a 256-bit data key in header magic `XNV1` with version-bound AAD; files use AES-256-GCM (`XNE1`, random 96-bit nonce, `xnotes-vault-file-v1` AAD). Format-2 names use deterministic AES-256-GCM-SIV per directory key derived by HMAC-SHA256(data key, 128-bit dirId), base32 output, dirId in AAD; conflict suffix tokens preserve base names. Secrets/working data are excluded from backups; zeroization is best-effort on managed runtimes/flash.
- **VLM/LLM threat boundary:** described in [LLM chat and VLM Math Studio tools](llm-and-vlm-tools.md) and repository `SECURITY.md`; model-proposed code is untrusted and gated per tool, and Python executes in-process with the app's Android sandbox plus path guard (not an OS containment boundary).

## Repository map (high level)

| Path | Contents |
| --- | --- |
| `app/src/main/java/com/xnotes/canvas/` | Paged canvas/input/render state, live ink, selection, insert-space/omit, table interactions |
| `app/src/main/java/com/xnotes/core/` | Models, geometry, history, stroke/shape math, flow engine, PDF/text/chat/sync/tab engines, vault name format |
| `app/src/main/java/com/xnotes/crypto/` | Vault encryption/name crypto, OpenPGP key/message handling |
| `app/src/main/java/com/xnotes/python/` | Runtime bridge, ComputeManager, package manager, sandbox store, notebook model, foreground service |
| `app/src/main/java/com/xnotes/share/` | TLS identity, ShareServer API, companion protocol, Room grants/devices |
| `app/src/main/java/com/xnotes/platform/` | Android OCR/LLM clients, PDFium/tree-sitter bridges, sync services, updates, import/share helpers |
| `app/src/main/java/com/xnotes/ui/` | Compose UI, editor, explorer, Math Studio, LLM chat, tables, settings, wiki, tutorial |
| `app/src/main/python/` | `xnotes_kernel.py`, `polars.py`, `manim.py`, `manim_physics.py` |
| `app/src/main/assets/wiki/` | Localized wiki Markdown (`en`, `pt-BR`, `zh-Hans`, English fallback) |
| `app/src/main/assets/scm/`, `fonts/`, `licenses/`, `templates/` | Bundled grammars, fonts, license texts, templates |
| `app/src/main/cpp/` | Vendored PDFium, tree-sitter, grammars, JNI/CMake |
| `docs/` | Protocol, text-reflow, native benchmark and share/sync design notes |
| `REUSE.toml`, `LICENSES/` | REUSE metadata and canonical license texts |
