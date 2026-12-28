# Preferences reference

Preferences changes apply immediately and save automatically. Use the search field at the top to find any setting by name or description; categories are listed when **Split settings into categories** is on (Device → Drawing) and the page can be shown as one list when off. Each category page ends with **Reset this page** (Security and Device place reset controls slightly differently); Device also has **Reset everything**. Resets change preferences only, never notes.

## Appearance

- **App icon:** choose among built-in launcher icons: **Classic** (polygon bear) plus **Blue**, **Green**, **Inverse**, **Orange**, **Pink**, **Purple**, **Red**, **Solid**, and **Yellow** atom variants. Each switches a real manifest activity alias for the app-drawer icon. Importing custom launcher icons is intentionally not offered by the Android launcher mechanism; source icon packs under `assets/icons/` are converted at build time.
- **Theme:** System (follow OS), Dark, Light, or OLED black (default Dark in this fork’s saved configuration; OLED uses true-black surfaces). Light theme uses neutral white surfaces/accent-filled selections.
- **System colours / Colours:** use Android 12+ wallpaper Material colours, or choose Custom: accent seed and optional surface seed, plus **Material style** (Soft/Tonal Spot, Vivid/Vibrant, Original/Fidelity, Playful/Expressive, Fresh/Fruit Salad, Clean/Rainbow, Muted/Neutral, Grayscale/Monochrome). The surface picker can be greyed/disabled for single-tone/accent-derived surfaces.
- **Contrast:** Material contrast from reduced (-1) through standard (0) to high (1).
- **Shape / Corners:** Sharp, Rounded, or Soft global corner style; individual panels may expose a corner ladder (Sharp/Rounded/Soft or 0–48) where applicable.
- **Liquid glass:** turn on experimental glass chrome (Android 12+ blur; Android 13+ AGSL refraction) with an **Intensity** slider (0–100, default 50). Applies to floating/docked toolbars, in-window menus, side panel, and floating chrome; Home/canvas remain solid. Changing theme/glass may invalidate backdrop captures.
- **Window decoration** / hide-window-decoration option where exposed affects system bar decoration handling.

## Toolbar

- **Style:** Docked or Floating; **Position** Top, Bottom, Left, Right; **Size** Compact, Regular, or Comfortable. Long-pressing/dragging a toolbar edge can also relocate it.
- **Preview/workspaces:** the page previews the current Polars Notes or Canvas toolbar. **Configure toolbars** opens a two-pane studio with a scalable device preview, Bar / Size & position / Elements tabs, searchable tool categories with descriptions, drag-and-drop sections/lanes, saved Polars workspaces, built-in templates, and show/hide controls for shapes/connectors. Sections can distribute continuously or by Start/Center/End regions.
- **Configured elements** include Home/title/sidebar/tabs, pen family (Pen, Dashed, Calligraphy, Speed, Taper, Highlighter, Unified pen), Eraser, Pan, Select, Shape, Text, Text box, Table, Tape, Insert/Image, Math Studio, Reader, Markup, Ruler, Screenshot, Magic wand, Undo/Redo, page nav/search/chat, Styles/Margins/View/Settings/Zoom/Fit/Zoom lock/Fullscreen, Colours, Pencilcase, Insert space/Omit, View menu, Canvas Waypoints/Minimap, dividers/spacers, and chat.
- **Configure selection and tab bars:** tap actions to show/hide and long-press-drag between the floating selection bar and its 3-dot menu, or reorder tab-bar tools on each side. The tab bar can hold Home/back (`<`) and Side panel on the left; Preferences, Settings, Cast, timers, and Time with Battery on the right. Fresh installs include Home, Side panel, Settings, Cast, and Time+Battery; Preferences/timers can be added with the **+** menu.
- **Colour swatches / shapes:** choose the toolbar colour count and hide unused shapes/connectors from pickers. **Split toolbars:** share a split toolbar between notes/canvases or keep separate layouts; choose shared/mixed style for each interface.
- **Pencilcase / zoom bar:** display toggles live under Preferences/notes where exposed; pencilcase preset widths can be annotated as none/dot/number.

## Pen and stylus

- **Side buttons 1 and 2:** assign what holding each pen button activates (Eraser, Pan, Select, None) and what a click runs (Undo, Redo, toggles, Previous page, Tool settings, Hide tabs, Debug, None). Device-specific pens (Samsung S Pen, OnePlus Stylo, Xiaomi Focus Pen Pro, Redmi Smart Pen, Positivo Vision Pen, HONOR Magic-Pencil 4s, Huawei M-Pencil 3, Lenovo Tab Pen Plus) map their reported buttons/keys into these actions.
- **Hover:** allow the assigned Eraser/Pan button to work while hovering on supported pens.
- **Double-tap:** map stylus barrel double-tap (pens without side buttons) to a tap action.
- **Shapes and rotation:** **Snap held strokes to shapes** (default on; dwell at stroke end snaps to line/rectangle/circle/ellipse/polygon/polyline/smooth curve/function graph) and **Snap rotation** with **Step** 1°, 15°, 30°, 45°, 90°, or 180° (default 1°/on; also editable in Select/Lasso modal).
- **Stylus calibration:** guided crosshair calibration measures X/Y shift; manual **Stylus offset X/Y** in dp fine-tunes parallax (clamped to calibrator max). Reset option restores zero offsets.
- **Pen popups:** per-tool settings for thickness, pressure sensitivity, stabilization (Strength/Crossover), opacity, glow, snap, speed-pen thinning/smoothing/top speed, calligraphy multiplier, taper tip, dash/gap, highlighter tips/intensity/background/expand range.
- **Eraser popup:** stroke/area/lasso modes, item-kind filters, grow with speed, scale, switch back, scribble erase, markup erase, size.

## Touch and keys

- **Draw with finger (default off):** off means a finger pans and two fingers zoom/pinch; on lets a fingertip draw. Stylus always draws.
- **Scroll momentum (default on):** a flick glides after the finger lifts.
- **Zoom lock pan:** single-finger, double-finger, or none panning while zoom is locked.
- **Multi-finger taps:** map two-, three-, and four-finger clean taps to actions (Undo, Redo, toggles, Previous page, tool settings, Hide tabs, Debug, None; four-finger default Debug).
- **Palm rejection** and finger/eraser behaviour as exposed; **Volume keys turn pages** (default off).
- **Canvas zoom lock/gesture** options and two-finger zoom pill behaviour.

## Notes

- **Start in fullscreen** (auto/default or explicit), **Open files in tabs**, **Keep screen on**.
- **Page margin/side margin** in px (default 16, range 0–80; 0 fits edge-to-edge) and **Hide page borders**.
- **Zoom limits:** enable min/max zoom percent for notes (min 20%–1600%, default min 50%, max 400%) and separate canvas min/max zoom percent (default 2%–6400%, bounds 1%–100000%).
- **Autoscroll speed** (View menu; default 20 tenths of mm/s, range 1–100; autoscroll off until started).
- **Performance:** page **Cache memory** budget (Automatic or manual MiB steps; automatic = 12 screens capped at 1/16 RAM, floor 64 MiB; manual up to min(1/4 RAM, 1024 MiB)), **Tab memory** budget (Automatic = heap-based; manual MiB; LRU unloads least recently used tabs and reopens from file), and **Disable front buffering** (only for ink flicker/lag; sends ink through ordinary canvas path). **Max cache resolution** (1024–4096 px, default 2048) caps page cache resolution.

## New notes

- **Filename template:** date/time tokens `YYYY`, `MM`, `DD`, `HH`, `mm`, `ss`, and `#` for next free number, with live preview and presets.
- **Default page size/orientation** (named sizes or Custom width/height in millimetres, 0.01 mm display precision; custom bounds enforced) and **page colour** (follow theme or explicit).
- **Default page template/pattern** and **Invert colours by default** (off by default; applies to new notes/canvases only, never existing files).
- Defaults apply only to newly created notes/canvases; existing documents keep their own styles.

## Text and code

- **Markdown shortcuts** (`#` headings, lists, `**bold**`, etc.), **Detect equations** (`$...$`, `$$...$$`, `\(...\)`, `\[...\]`), **Slash commands** at word start, **Translate callout titles** (off keeps Note/Tip/Important/Warning/Caution in English).
- **Default code language** for Paste as Code and code toggle (default `cpp`; `plain` disables highlighting), and **Imported Helix code theme** (`.toml`; import/reset to built-in colours).
- **Fonts:** import `.ttf`/`.otf` files into font pickers (stored under `filesDir/fonts`, included in settings backups); remove custom fonts. Bundled families plus generic Sans/Serif/Mono/Hand tokens are available; imported fonts can be previewed in their own face. Font list includes Fira Code/Sans, IBM Plex Mono, Inter, JetBrains Mono, Lato, Lora, Montserrat, Nunito, Open Sans, Playfair Display, Poppins, Raleway, Roboto/Mono, Source Code Pro/Sans 3, Ubuntu/Mono, etc.

## Home and files

- **Home opens to:** top folder, last folder used, or shelves (Recent and Pinned under notes folder).
- **Default explorer layout** (List/Grid/Gallery/Column/Timeline) and **switcher layouts** (at least one must remain on; order follows enum/configured order).
- **Sidebar sections:** show/hide Recent, Templates, Pinned, Colours, Files, Sync, Trash (only when retention keeps Trash), About; Sync/Files/About can be hidden independently.
- **Explorer display:** per-folder view memory; folder counts; file extensions; hidden dot files/folders; date style relative/day/date; tap opens vs previews; easy tap-to-preview; folder sorting natural numeric aware.
- **Colour names:** open the Colour names page to assign or clear names for palette codes (stored in `.xnote/color-names.json`).
- **Trash retention:** 0 = delete immediately; 7/30 days; `TRASH_FOREVER` until emptied manually.
- **Imports:** **Import PDFs as** Ask / PDF / Note; **Automatically import `.sdocx` files** (off by default; recursive scan converts and deletes source only after successful note write; same-stem existing notes skip source). Reader/scanner related options and **PDF heading bookmarks** on export.
- Colour names/metadata/pins live in the notes folder sidecars; folder-local data travels with folder sync.

## Sync

- **Cloud service:** Google Drive (default), Nextcloud, Filen, Dropbox, or WebDAV. Selecting a service changes the active provider; each provider’s credentials/records stay on disk until explicitly disconnected.
- **Account:** connect/sign in/disconnect for the selected service; Drive shows the `Polars` folder note; other providers show own service name/sign-in sheet; configuration errors like missing Drive OAuth client or failed sign-in are shown inline.
- **On this device:** **Sync downloads** — when opened or automatically (auto also triggers a check when selected); **Sync interval** 1, 3, 5, 15, 30 minutes or 0 = manual only (default 3); **Wi-Fi only** switch (default off).
- **Status/Sync page:** link opens the full Sync screen with Changes, Needs you, Synced, Cloud-only, Not synced, Recent, settings, push/pull/fetch/sync actions, conflict prompts, log, and provider-specific options. See [Sync, security, backups, and updates](sync-security.md).

## OCR, handwriting, AI models, and LLM optimizations

- **Handwriting recognition language:** BCP-47 tag (default `pt-BR`), limited to ML Kit languages; used by Convert to text, table-cell OCR, and handwriting-to-code. Download/delete language models with progress/size feedback; first use downloads automatically.
- **Handwritten math (Math OCR):** choose **TexTeller 3.0** (default), **pix2text-mfr 1.5**, **PP-FormulaNet-L 1.0**, or **Custom LLM API**. For on-device models the card shows description, training data, license, size, RAM/speed guidance, and upstream website, plus Download/Retry/Cancel/Delete with progress and HTTP Range resume; each model downloads its pinned SHA-256-verified ONNX/tokenizer files only when chosen from `Sponka-Math-Models` GitHub Releases and works offline. Structural fallback works without an installed/configured model. Custom LLM API shows API URL, optional API key (stored encrypted in AndroidKeyStore-backed `math_llm_secure.xml`, never in settings backups), model, optional prompt (with Reset prompt), a **Test** button that sends a generated sample formula, an unencrypted-HTTP warning for non-local `http://` URLs, and a privacy note that the handwriting image is sent to that server when invoked.
- **Speech to text (dictation and transcripts):** optional on-device Whisper Tiny model (~42 MB, three pinned Hugging Face files). Shows download progress/retry/cancel, a downloaded status with delete confirmation, and the licence note; nothing downloads until you press Download. Works offline after installation and provides the microphone buttons in text fields/chat plus the floating transcript pane for stored recordings. Dictation's temporary PCM file is deleted immediately after conversion.
- **AI models (LLM profiles):** list saved profiles; **Add model** opens profile editor with name, provider (Gemini, OpenAI, Claude, Custom), model ID, optional base URL, API key (stored separately); existing profiles can be edited/deleted (delete removes key).
- **Role defaults:** Light default and Reasoning default pickers (both choose from saved profiles; fallback first profile if stale). Background role (Light/Reasoning) is under LLM optimizations.
- **LLM optimizations:**
  - **Use RAG retrieval** (default on), **RAG chunk size** (200–4000, default 800), **Top chunks** (1–10, default 4), **Embed notes on save** (default on).
  - **Lazy note tools** (default on): metadata plus `read_note` tool.
  - **Send only active selection** (default on).
  - **Verbatim chat history** window (2–20, default 6), **Rolling summary** (default on).
  - **Extract images to text once** (default on), **Strip images from chat history** (default on), **Max image edge** (256–2048 px, default 1024), **Low-detail image tiles** (default off).
  - **Prompt caching** (default on), **Background task model role** Light/Reasoning (default Light), **Trim formatting bloat** (default on), **Max output tokens** (128–8192, default 4096).
  - **Chat pane width fraction** (0.28–1.0, default 0.42) and **height fraction** (0.35–1.0, default 0.76) plus persisted X/Y position; pane can also be dragged/resized directly.
- **Ollama/custom endpoints:** base URL blank uses provider default; custom endpoints must expose OpenAI-compatible chat completions; plain `http://` endpoints are allowed for local servers but not TLS-protected.

## VLM policies

A dedicated page (`PrefCategory.VLM_POLICIES`) groups every tool in `MathStudioCatalog` by pane (Calculator, Solver, Graph 2D, Graph 3D, Fields, Calculus, Symbolic, Units, Data lab, Matrix, Python, Catalog, Math Studio) with a **Allow / Ask / Deny** choice per tool:

- **Allow:** run without confirmation.
- **Ask (default):** pause the model tool call (up to 180 s) and show the approval dialog with tool pane/name/title/description, argument JSON, and—when present—Python code in a separate syntax-colored, copyable code block; Allow/Deny.
- **Deny:** block execution and return `denied: true` error to the model.
- **About these policies** card explains the model. Saved choices live in ordinary app preferences (`Preferences.vlmToolPolicies`, under `config/`; no secret keys), survive restarts/settings backup/Android backup allowlist, and merge with defaults (missing = Ask). **Reset this page** resets all policy choices to Ask.
- Use Ask/Deny for Python/note-writing actions you do not want autonomous. Policy checks happen before every tool, including auto-created named Math Studio instances. See [LLM chat and VLM Math Studio tools](llm-and-vlm-tools.md) for the tool list.

## Security

- **Encrypted folders:** create from Home `+` → **New encrypted folder**; enter name/password/confirm (≥8 chars, no recovery), Argon2 memory/iterations/lanes or Quick/Default/Strong presets. Vaults start locked; lock zeroes key/working files. Format-2 encrypts names and contents; legacy format-1 readable.
- **OpenPGP keys:** list keys; **New key** (name, email, passphrase ≥8 chars) generates Ed25519 + Curve25519/X25519; import public/private keys; export public key; export wrapped private key for backup; delete keys. Private keys stored passphrase-wrapped in `filesDir/pgp/`.
- **Encrypted note exchange:** **Export encrypted** from note ⋮ menu signs with your key and encrypts to a recipient public key; **Import encrypted note** in Home `+` opens `.pgp` files; original/other notes stay unchanged.
- **Port old notes:** scans for old fork shape formats, writes verified backups, rewrites to current shapes, skips open files and checks each write.
- **App lock/biometric options** as available on the device use Android authentication; secrets remain app-private.

## Device

- **Cache memory** slider: Automatic or manual MiB steps (device-dependent max, floor 64 MiB); description shows what Automatic computes on this device. **Tab memory** slider: Automatic (heap-derived) or manual; explanation of LRU tab unloading/reopen. **Page cache resolution** choices: 1024, 1536, 2048, 2560, 3072, 4096 px.
- **Drawing:** **Disable front buffering** (ink fallback for flicker/lag); **Split settings into categories** (turns category list vs one-page list on/off).
- **Backup:** **Export settings** / **Import settings** — portable ZIP of every preference, toolbars, pens, theme, gestures, note defaults, explorer views, sync options, AI profiles without keys, performance options, fonts, templates, stickers, code theme. Notes, notes folder URI, pins, recents, window state, and secrets (API keys, cloud credentials, PGP private keys, companion pairing) are excluded. Import merges/applies live and validates paths.
- **Reset:** **Reset this page** resets only Device memory/backbuffer/prefsCategories/backup? (Device resets memory/front buffering/split categories); **Reset everything** returns every preference to defaults, removes temporary/session preferences? (keeps notes, imported fonts/code theme, personal files).
- **Debug/recording** controls as exposed (e.g. debug HUD toggled via four-finger tap/gesture mapping, recordings/notifications helpers); recordings/temporary caches are app-private and excluded from backup.
- **App version/update controls** live in About: Automatic updates switch, Check for updates, Install update when ready, release notes/status, project links, licenses.

## Practical notes

- **Search** matches setting names and descriptions; search results open the setting directly, so you do not need to remember its category.
- **Backups vs sync:** settings backups are manual ZIP files for preferences/assets only; note sync is a separate mechanism. Preferences changed by a settings import take effect live, including sync cadence/tabs/page setup/theme and `SyncEngine` provider selection.
- **Resetting:** category resets rebuild only that category’s fields from factory defaults; other categories stay as set. Reset everything does not touch notes, vaults, or app-private notes caches.
- **Defaults in this build** may differ from older docs after migrations; `Preferences.fromJson` falls back to safe defaults for malformed fields, clamps out-of-range numeric values, and migrates legacy keys (single/dual material seeds, retired model IDs, legacy tab/pen fields).
