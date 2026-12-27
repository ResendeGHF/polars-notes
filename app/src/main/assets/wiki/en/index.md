# Polars Wiki

Welcome to the in-app technical documentation. Every page is plain Markdown stored in `assets/wiki/<locale>/` and rendered read-only inside Polars without network access. Links stay inside the doc set; `polars://` actions open Preferences, replay the setup guide, start the interactive tutorial, or close the wiki.

## Start here

- **[Interactive tutorial](polars://tutorial)** — guided hands-on tour on temporary practice files. It highlights real controls for Home and note menus, drawing/erasing/shapes/tables, Preferences (including LLM and VLM policies), encrypted folders and OpenPGP, Math Studio (Calculator, graphs, Matrix, Python Notebook, instances, LLM tools), canvas tools, LLM chat, and the Wiki, then discards practice files and restores preferences.
- **[Run setup guide](polars://setup)** — choose the notes folder and revisit appearance, writing, imports, updates, and optional services. It only changes settings.
- **[Open Preferences](polars://preferences)** — jump to settings.
- **[What’s new since the last push](whats-new.md)** — complete feature inventory added on top of the previous pushed baseline.
- **[Architecture and file formats](architecture-and-formats.md)** — storage layout, codecs, indexing, sync, Python runtime, and security boundaries for technical readers.

## Wiki pages

| Page | What it covers |
| --- | --- |
| [What’s new since the last push](whats-new.md) | Consolidated inventory of every feature area added since the last pushed baseline: ink/tool upgrades, tables/OCR, Math Studio/Matrix/Python/instances, LLM/VLM tools and chat, navigation/links, sync/Cast/security, updates, and documentation. |
| [Notes, drawing, and pages](notes-and-drawing.md) | Paged notes vs infinite canvases, complete toolbar, pens/highlighter/eraser/shapes/selection/text/tape/omit/ruler/eyedropper, tool models and undo, links and shared back stack, pages, PDFs, reading mode, tabs, infinite canvas, shortcuts, and troubleshooting. |
| [Tables and data](tables-and-data.md) | Native tables and flow tables, table style/surface rendering, inline and sheet cell editing, row/column operations, numeric alignment/overflow, table-cell OCR and fractions, copy formats, Data lab and Matrix hand-off, persistence, and limits. |
| [Home, files, imports, and exports](home-and-files.md) | Sidebar and explorer layouts, organising/search indexes, templates/stickers/audio, import formats and policies, Scan pages/Trace camera, export/share, backups, graph, and troubleshooting. |
| [Math Studio and Calculator](math-studio.md) | Full technical guide with expression syntax, calculator, Solver, 2D/3D graphs, Fields, Calculus, Symbolic, Units, Data lab, Matrix calculator/result placement, Python summary, instances/snapshots, LLM automation, animations, maths keyboard, worked examples, and errors. |
| [Python Notebook](python-notebook.md) | Chaquopy/CPython architecture, sessions/kernels, Compute Manager, notebook UI and cells, Markdown/code, rich outputs, sandbox files and path guard, bundled scientific stack and Polars layer, package manager trust model, inserting outputs into notes/canvases, persistence, and troubleshooting. |
| [Study, OCR, handwriting, and AI](study-ai.md) | Handwriting OCR, handwriting-to-maths, handwriting-to-code, LLM profiles/roles, LLM to Abstract, handwritten-to-LaTeX/Markdown, Trace scan and AI Tune, Text to handwriting, AI request formats, and troubleshooting. |
| [LLM chat and VLM Math Studio tools](llm-and-vlm-tools.md) | Floating chat pane, conversations, attachments, token-saving pipeline, Markdown/LaTeX/code rendering, secure per-tool Allow/Ask/Deny policies, approval dialog, all 39 Math Studio tool names/behaviour, default named instance persistence, workflows, and limitations. |
| [Sync, security, backups, and updates](sync-security.md) | Google Drive, Nextcloud, Filen, Dropbox, WebDAV sync architecture, desktop companion mutual-TLS live sync, Cast, encrypted folders format 1/2, OpenPGP, privacy/local-first model, settings backups, updates/releases, help/resets. |
| [Preferences reference](preferences.md) | Every Preferences category and setting with defaults and ranges: Appearance, Toolbar, Pen/stylus, Touch/keys, Notes, New notes, Text/code/fonts, Home/files, Sync, OCR/LLM, VLM policies, Security, Device, plus search, reset, and backup behaviour. |
| [Architecture and file formats](architecture-and-formats.md) | `.pnote`/`.pcanva` bundle structure, manifest/assets, Math Studio JSON snapshots, Python sandbox serialization, sidecars, search/RAG indexes, PDF pipeline, sync planner and vault opaque handling, release/build stack, and repository map. |

## Design principles

- **Local-first:** no Polars accounts, telemetry, ads, or analytics. Notes stay on the device unless you enable an optional service (sync, companion, Cast, LLM) or export them.
- **Editable, vector-first data:** ink strokes, shapes, text/flow content, formulas, tables, images, audio, links, and Math Studio/Python state stay structured in note bundles; exports flatten only when the target format requires it.
- **Automatic saves with safety:** changes mark the document dirty, autosave is debounced, writes use temp-snapshot→validate→replace paths, and `.pnote` writes can splice manifest tails while preserving stored assets. Use **Undo/Redo** freely; History covers pages and formatting too.
- **Deterministic local maths:** the calculator, Solver, plots, fields, calculus, symbolic engine, Units, Data lab, and Matrix engine run locally without a network; the AI/VLM layer is optional and tool-gated.
- **Explicit trust boundaries:** cloud accounts, LAN Cast/companion, LLM providers, Python packages, and model-invoked tools are opt-in and documented with their data flows and limitations in the repository `PRIVACY.md` and `SECURITY.md` and in [Sync, security, backups, and updates](sync-security.md).

## How to read this wiki

- **Feature guides** explain what each control does and how state is stored.
- **Technical notes** call out formats, limits, algorithms, and security boundaries.
- **Worked examples** use concrete inputs and expected behaviour.
- **Troubleshooting** sections list common causes and fixes.
- The wiki is read-only reference material; it never changes your notes. To change settings use the highlighted links or Preferences; to practise use the interactive tutorial.
- If a non-English page is missing, the app falls back to the English page for that topic automatically.
