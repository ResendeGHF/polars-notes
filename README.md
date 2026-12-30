# Polars

Polars is a fork of the Android handwriting and PDF-annotation application **xnotes**, aimed at scientific, engineering, and study workflows. It is based on xnotes v0.9.14, includes selected changes from Sponka, and carries fork-specific work for mathematics, symbolic and numeric calculus, CAS, OCR, LLM-assisted workflows, metadata, encryption, desktop synchronization, a linux companion, and workflow tooling. Its encrypted-folder layout follows the open design principles of Cryptomator (encrypted contents and obscured file/folder names) without bundling Cryptomator code; Polars uses its own vault format and does not open Cryptomator vaults directly. See the attribution under [Licensing and source references](#licensing-and-source-references).

- **APP version:** `1.0.04` (`versionCode` 109) — see [CHANGELOG.md](CHANGELOG.md)
- **Application ID:** `com.notes` (debug builds: `com.notes.debug`, suffix `-debug`)
- **Platform:** Android 8.0+ (API 26), `compileSdk`/`targetSdk` 36, `arm64-v8a`
- **Source license:** MIT for project-authored code, with REUSE-annotated third-party components
- **Release channel:** GitHub Releases only; this repository carries no app-store metadata or alternate-distribution packaging

## Summary

- [Technical stack](#technical-stack)
- [Build from source](#build-from-source)
  - [Requirements](#requirements)
  - [Commands](#commands)
  - [Docker build (optional)](#docker-build-optional)
    - [Requirements](#requirements-1)
    - [Build the image and debug APK](#build-the-image-and-debug-apk)
    - [Run other Gradle tasks](#run-other-gradle-tasks)
    - [How the container is wired](#how-the-container-is-wired)
    - [Rebuild and cache management](#rebuild-and-cache-management)
  - [Optional Google Drive sync credentials](#optional-google-drive-sync-credentials)
  - [Release signing and reproducibility](#release-signing-and-reproducibility)
- [File format and storage model](#file-format-and-storage-model)
  - [Native note bundles](#native-note-bundles)
  - [Sidecar directory](#sidecar-directory)
  - [Settings backup](#settings-backup)
- [Core xnotes features retained](#core-xnotes-features-retained)
  - [Ink, tools, and editing](#ink-tools-and-editing)
  - [PDF, reading, and export](#pdf-reading-and-export)
  - [Stylus support](#stylus-support)
  - [Organising notes](#organising-notes)
- [Polars fork additions](#polars-fork-additions)
  - [Exclusive Polars implementations](#exclusive-polars-implementations)
  - [Workspace, navigation, and UI](#workspace-navigation-and-ui)
  - [Import, conversion, and interoperability](#import-conversion-and-interoperability)
  - [Mathematics, OCR, and data-analysis tools](#mathematics-ocr-and-data-analysis-tools)
  - [Automatic updates](#automatic-updates)
- [Performance and algorithmic complexity reductions](#performance-and-algorithmic-complexity-reductions)
- [Security, privacy, and cryptography](#security-privacy-and-cryptography)
  - [Network destinations](#network-destinations)
  - [Android Backup and secret handling](#android-backup-and-secret-handling)
  - [Encrypted folders (vault)](#encrypted-folders-vault)
  - [OpenPGP export/import](#openpgp-exportimport)
  - [Google Drive authentication and sync security](#google-drive-authentication-and-sync-security)
  - [Other cloud sync authentication and security](#other-cloud-sync-authentication-and-security)
  - [Python execution, packages, and model-invoked tools](#python-execution-packages-and-model-invoked-tools)
  - [LAN / desktop companion transport](#lan--desktop-companion-transport)
  - [Integrity and update boundaries](#integrity-and-update-boundaries)
  - [Privacy-relevant permissions](#privacy-relevant-permissions)
- [File synchronization](#file-synchronization)
  - [1. Google Drive sync (optional)](#1-google-drive-sync-optional)
  - [1.1 Other cloud providers: Nextcloud, Filen, Dropbox, and WebDAV (optional)](#11-other-cloud-providers-nextcloud-filen-dropbox-and-webdav-optional)
  - [2. Linux desktop companion (mutual-TLS live sync)](#2-linux-desktop-companion-mutual-tls-live-sync)
  - [3. Manual exchange](#3-manual-exchange)
- [Repository layout](#repository-layout)
- [Testing](#testing)
- [Licensing and source references](#licensing-and-source-references)
- [Known limits](#known-limits)

## Technical stack

| Area | Implementation |
|---|---|
| UI | Kotlin, Jetpack Compose, Material 3 |
| Min/target SDK | API 26 / API 36 |
| Build | Gradle 8.13, Android Gradle Plugin 8.12.3, Kotlin 2.2.21, KSP |
| Native rendering | Vendored PDFium (`chromium/8076`, commit `8ca5b735df4263f43c830479b78213854a392c22`) and tree-sitter 0.25.6 plus bundled grammars, built with CMake |
| PDF | PDFium JNI bridge for page rendering; PDFBox Android for font and document work |
| OCR and ML | ML Kit Digital Ink Recognition, ONNX Runtime 1.30.0 for optional handwritten-math recognition and optional on-device Whisper Tiny speech-to-text (dictation and audio transcripts); Room and WorkManager for the local task index, alarms and opt-in periodic sync |
| Python runtime | Chaquopy 17.2.0 with Python 3.10 (`arm64-v8a`), NumPy 1.23.3, SciPy 1.8.1, SymPy 1.12.1, Matplotlib 3.6.0 (Agg), Pillow 11.0.0, plus bundled Polars-, Manim-, Manim Physics-, Qiskit- and Qiskit Aer-compatible modules |
| Cryptography | Bouncy Castle 1.79 (`bcprov`, `bcpg`, `bcpkix`) |
| Local databases | Room/SQLite for companion devices/grants; SQLite for local LLM retrieval index |
| Minimum native ABI | `arm64-v8a` only |

## Build from source

### Requirements

- JDK 17 or newer supported by Gradle 8.13 (source and target compatibility are Java 17)
- Android SDK Platform 36 with build tools accepted by AGP 8.12.3
- Android NDK `27.0.12077973`
- CMake `3.22.1`
- Network access to Google Maven, Maven Central and the Chaquopy/PyPI package index for Gradle/Python dependencies on the first build (subsequent `--offline` builds reuse the Gradle and pip caches)
- A CPython 3.10.x host interpreter for Chaquopy's pip step: a trimmed standalone interpreter is vendored at `tools/python310-linux-x86_64.tar.gz` and extracted automatically into `build/python310` by Gradle. Set `CHAQUOPY_BUILD_PYTHON` to use another CPython 3.10.x installation instead

The native libraries are built from vendored sources under `app/src/main/cpp/`; no native source is fetched during the build. PDFium and its third-party sources, tree-sitter, and all bundled tree-sitter grammars are compiled by CMake into `libxnotespdf.so` and `libxnotests.so`. Native libraries are linked with 16 KB page-size alignment (`-Wl,-z,max-page-size=16384`) and without a build-ID note for reproducible output.

Point Gradle at the Android SDK either with `ANDROID_HOME`/`ANDROID_SDK_ROOT` or with `sdk.dir` in a local, untracked `local.properties`:

```properties
sdk.dir=/path/to/android-sdk
```

### Commands

```bash
export JAVA_HOME=/path/to/jdk-17

./gradlew :app:assembleDebug --console=plain
./gradlew :app:assembleRelease --console=plain
./gradlew :app:compileDebugKotlin --console=plain
./gradlew :app:testDebugUnitTest --console=plain
# Cached offline verification
./gradlew :app:testDebugUnitTest :app:assembleRelease --offline --console=plain
```

The Chaquopy runtime/tool plugin and wheel downloads are cached by Gradle/pip after the first online build. Python source lives in `app/src/main/python/`: `xnotes_kernel.py` (per-session namespaces, path, process and network sandbox guards, rich-output protocol and cancellation), `polars.py` (the bundled Polars-compatible DataFrame layer), `manim.py` (the bundled Manim-compatible animation layer), `manim_physics.py` (the bundled pure-Python Manim Physics-compatible layer), and the `qiskit/` + `qiskit_aer/` packages (bundled Qiskit/Qiskit Aer-compatible circuit and statevector-simulation layers). The optional pure-Python package manager fetches an allowlist of wheels from PyPI at runtime; the bundled scientific stack remains read-only and available offline.

Build outputs:

- Debug APK: `app/build/outputs/apk/debug/app-debug.apk`
- Release APK: `app/build/outputs/apk/release/app-release.apk`

Install a debug build on a connected device:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Docker build (optional)

A ready-to-use Android toolchain image is provided for hosts without the SDK, NDK, or CMake installed. The image contains JDK 21, Android SDK Platform 36, build-tools 35.0.0, NDK 27.0.12077973, and CMake 3.22.1. Docker is optional: the normal host workflow (`./gradlew :app:assembleDebug`) remains unchanged.

#### Requirements

- Docker Engine or Docker Desktop with the Compose v2 plugin (`docker compose version` must work)
- At least 8 GB of memory available to the container build
- Several GB of free disk space for the image and the NDK, plus space for Gradle caches and APK outputs
- Network access on the first image build and the first Gradle run (the SDK packages, Gradle wrapper, and Maven dependencies are downloaded once and cached)

#### Build the image and debug APK

```bash
docker compose build
docker compose run --rm android
```

`docker compose run --rm android` runs the default command `./gradlew :app:assembleDebug --console=plain`. The APK is written to the host checkout at `app/build/outputs/apk/debug/app-debug.apk` and can be installed as usual:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

#### Run other Gradle tasks

Any Gradle task can be run in the same image; the working tree and `gradle-cache` volume are reused between runs:

```bash
# JVM unit tests
docker compose run --rm android ./gradlew :app:testDebugUnitTest --console=plain

# Compile Kotlin only
docker compose run --rm android ./gradlew :app:compileDebugKotlin --console=plain

# Unsigned release APK (see signing note below)
docker compose run --rm android ./gradlew :app:assembleRelease --console=plain
```

#### How the container is wired

- The repository is bind-mounted at `/workspace`; the Dockerfile contains the toolchain only and never copies source or credentials into the image.
- The named volume `gradle-cache` is mounted at `/home/builder/.gradle`, persisting the Gradle wrapper distribution, downloaded dependencies, and build caches between container runs.
- `docker/sdk.properties` (containing `sdk.dir=/opt/android-sdk`) is mounted over `/workspace/local.properties`, so a host SDK path in `local.properties` does not leak into the container.
- `docker/empty.properties` is mounted over `/workspace/keystore.properties`, so container release builds are unsigned by default. Host release signing (`keystore.properties`) continues to work unchanged for local `./gradlew` builds; to sign inside Docker, mount a signing keystore and a `keystore.properties` whose `storeFile` points to the mounted path.
- A local, gitignored `drive-credentials.properties` is visible through the bind-mounted workspace and is read by `app/build.gradle.kts`; it is never baked into the image. If absent or empty, the build still succeeds with Drive sync disabled.
- Generated files are written back to the host checkout with the UID/GID used when building the image. The defaults are `1000:1000`; if your host user has a different UID/GID, build the image with matching ownership:

```bash
DOCKER_UID=$(id -u) DOCKER_GID=$(id -g) docker compose build
```

#### Rebuild and cache management

- After changing source files, just re-run `docker compose run --rm android`; the image does not need rebuilding.
- After changing `Dockerfile`, `docker-compose.yml`, or the toolchain versions, rebuild the image:

```bash
docker compose build
```

- To discard the Gradle cache volume and rebuild everything from scratch:

```bash
docker compose down -v
docker compose build --no-cache
```

- The image build downloads the Android command-line tools from Google and verifies its pinned SHA-1 before installing the SDK packages.

### Optional Google Drive and Google Calendar credentials

Google Drive sync uses a Desktop app OAuth client supplied at build time from an untracked `drive-credentials.properties` at the repository root (already listed in `.gitignore`). Copy `drive-credentials.example.properties` and fill in your own Google Cloud project's client:

```properties
drive.client.id=YOUR_CLIENT_ID.apps.googleusercontent.com
drive.client.secret=GOCSPX-YOUR_CLIENT_SECRET
```

Without this file (or with empty values), builds still compile and work locally, but Google Drive sync is disabled and Connect reports that the build has no Drive client set up. Never commit the populated file.

Nextcloud, Filen, and WebDAV need no build-time credentials: you sign in with your own account or server in the app. Dropbox uses its public OAuth PKCE app key and needs no per-build secret; the user signs in through the browser.

### Release signing and reproducibility

Release signing is optional and is read from an untracked `keystore.properties` at the repository root:

```properties
storeFile=/path/to/release.jks
storePassword=...
keyAlias=...
keyPassword=...
```

Without that file, the release APK is built unsigned for local inspection. With it, the release variant uses that signing config, enables R8 minification and resource shrinking, and disables the AGP-generated baseline profile task because that profile is not host-independent. Official releases are signed APKs published on GitHub Releases only. The pinned Gradle, AGP, Kotlin, NDK, CMake, and native sources are intended to keep output stable across build hosts. Version metadata lives in `app/build.gradle.kts`.

For a minor fix, bump only `versionCode` while keeping `versionName` unchanged. A push to `main` touching `app/build.gradle.kts` (or a manual **Release** workflow dispatch) refreshes the existing `v<versionName>` release asset without moving its tag or creating a new release; its title becomes `Polars <versionName> (<versionCode>)` and its body records `Version code: <versionCode>`. Installed builds see the higher `versionCode` in the automatic update check and offer the replacement APK.

Local release helpers: `python3 scripts/bump_version.py --help` updates `versionName`/`versionCode` and the README version line, while `python3 scripts/release.py --help` validates the committed version/changelog, pushes the matching `v<versionName>` tag for a new automated build, or pushes a `versionCode`-only refresh (with optional `gh workflow run` dispatch). Both support `--dry-run`; commit changes with a signed commit before tagging.

---

## File format and storage model

### Native note bundles

Polars keeps the xnotes formats:

- **`.pnote`** — paged notebook. A ZIP containing a deflated `manifest.json` and stored binary assets under `assets/` (images, embedded source PDF, audio, and related payloads).
- **`.pcanva`** — infinite canvas. Same ZIP container, with one flat item list, background metadata, viewport state, and named waypoints.
- **Legacy `.xnote` / `.xcanvas`** — still readable; saved files use the current extensions. The parser is forgiving: unknown item kinds are skipped and missing fields fall back to model defaults.

Strokes remain editable vector samples with tool configuration and per-sample pressure. Nothing is flattened on save. Writes use a temp-encode-then-copy path; `.pnote` saves can splice only the changed manifest tail in place while preserving untouched stored assets. Small destructive copies keep a backup until the replacement validates. Corrupt, truncated, or unreadable inputs are rejected before replacing a note.

The note/canvas manifest also carries optional ink-layer metadata (`layers`, `active_layer` and per-item `layer`, written only once layers are changed from the default single layer) alongside each document's Math Studio workspace snapshot (`math_studio` JSON), per-instance Math Studio snapshots (`math_instance` items with `math_json`), and each Python Notebook's cells, kinds, cached outputs, variable summaries, and sandbox files. Clickable links, note links, tables, formulas, images, audio, and sticky notes remain native editable items rather than flattened page images.

### Sidecar directory

Per-folder state lives beside the notes in a hidden `.xnote/` directory inside the user's SAF folder:

| Path | Purpose |
|---|---|
| `.xnote/colors.json` | Per-item colour codes |
| `.xnote/color-names.json` | Per-item colour names |
| `.xnote/pins.json` | Pinned items |
| `.xnote/metadata.json` | Per-note abstract and keyword metadata |
| `.xnote/templates/` | Imported/bundled template library |
| `.xnote/note-templates/` | Notes and canvases saved as reusable templates |
| `.xnote/syncignore` | Gitignore-style list for cloud sync exclusions (all providers) |
| `.xnote/trash/` | Local Trash; never synced |

`metadata.json` has the form `{"version":1,"notes":{"<file name>":{"abstract":"...","keywords":[...]}}}`. Abstracts are capped at 4,000 characters; keywords are capped at 32 entries of 64 characters each. The abstract and keyword chips appear in Preview and in the Info card, are editable through the shared metadata editor, and are matched by explorer search. Explorer search is backed by the app-private `note_keywords.db` inverted index (normalized terms, Unicode trigram map, and posting lists updated incrementally from each folder listing), so keyword/name queries stay fast without walking the folder tree; the database is a rebuildable cache excluded from Android backup.

Folder colours, metadata, pins, and templates travel with the notes folder. Notes inside an encrypted folder keep their sidecar data encrypted as well; in format-2 encrypted folders the sidecar files and folders are hidden behind encrypted names too.

### Settings backup

Preferences → Export & import → Backup writes a portable ZIP containing **every app preference** (appearance, toolbars, tools and gestures, defaults, explorer, imports, sync behavior, OCR/AI profiles, performance, updates, etc.), imported fonts, templates, stickers, and the imported code theme. Device-local state (notes folder URI, pins, recents, per-folder view records, window/session flags, one-shot onboarding/notification flags) stays on the source device. LLM API keys and other credentials are never included in settings backups and remain in private app storage. Import merges all app preferences while preserving device-local state and validates archive paths before writing assets.

---

## Core xnotes features retained

### Ink, tools, and editing

- Pressure-sensitive pen and highlighter input; stylus pressure, tilt where reported, and low-latency front-buffered rendering. Pen settings add adjustable ink opacity, **Circle to select** (a closed pen loop selects what it surrounds), and **Expand range** reaching 100 for pens while keeping the curved ink-width stops. Highlighter settings add round or square tips, **Keep in background** so highlights sit under later ink, and an **Expand range** toggle between 4–40 and 4–120.
- **Eraser:** **Stroke** removes whole items, **Area** cuts touched ink and shapes, and **Lasso** removes what a drawn loop encloses. **What to erase** selects the item kinds it may take; **Grow with speed** enlarges it during fast sweeps; plus scale lock, switch-back, PDF text-markup erasing, and scribble-to-erase. Erasing keeps incremental region repair and batched chain queries on both canvases.
- **Pan settings:** tapping the armed Pan tool opens its modal with **Pan along** X, Y, and Zoom toggles, a 1–10 **Sensitivity** slider, and **Glide** on/off, remembered across notes and canvases.
- **Screenshot:** drag a region on a paged note, resize it from its eight handles or drag inside it to move it, and use **Copy as image**, **Duplicate**, or **Share** from its floating bar.
- **Tape:** the tape modal shows a live tape-and-paper preview with **Straight**, **Rectangle**, and **Freehand** laying; **Solid**, **Stripes**, **Dots**, and **Grid** patterns; colour; **Thickness**; **Scale**; and **Reveal all** / **Cover all**.
- **Table:** draw editable tables with cell text/numbers on paged notes and style them by colour, fill, border, corner radius, thickness, dash/gap and neon/glow; pick rows or columns on the table bars to style just those cells. Table edit mode adds, deletes, reorders and resizes rows and columns, and tapping a cell edits it inline. Native and flow tables use solid, theme-derived surfaces (`surface`, header/band shades and accent outer frame/separators) instead of transparent alternating rows; numeric cells right-align consistently, fit long values or show a clean `#` overflow marker without ellipsis or partial glyph artifacts. **Edit table cells** opens a large Sponka sheet with card fields, row/column steppers, expressive cell entries and numeric/CSV copy-out (CSV, LaTeX, Markdown), plus **Send to Data lab** and **Send table to Matrix Calculator**. Table-cell handwriting is read with fast plain-text recognition (numeric values first; fractions normalised to `a/b`) into the selected cell or whole table, and ink can be converted from either stylus or finger. Flow-text tables are inserted from the text format bar or `/table` and the dialog offers borders (all, outer, horizontal, none), padding, line width/colour, header row, banded rows, tint, live preview, and **Default for new tables**.
- **Text and Text box:** the Text modal toggles **Markdown shortcuts**, **Detect equations ($...$)**, **Slash commands**, and **Translate callout titles** independently. Text boxes use the same rich flow layout as note text — font, size, colour/highlight, bold/italic/underline/strikethrough, headings, lists and checklists, alignment, links, and inline/display equations — edited in place on paged notes and infinite canvases, with a tap-to-wrap drag or auto-width tap creating new boxes. Re-tapping the armed Text box tool opens its modal, which sets app-wide defaults for new boxes — **Font**, **Size**, **Colour**/**Auto**, **Fill**, **Border**, **Thickness**, and **Corners** (Sharp, Rounded, Soft, or 0–48) — on both notes and infinite canvases; **Edit text** opens a selected box and **Change style** applies the same frame controls to it, with the frame saved with the note.
- **Select and Lasso:** tap the armed selection tool for its modal: switch between **Select** and **Lasso**, filter item kinds, require **Only fully enclosed items**, re-arm the previous pen with **Switch back**, snap selection moves to page margins, and set **Snap rotation** and its **Step** (1°, 15°, 30°, 45°, 90°, or 180°).
- Editable vector strokes for every tool; ink is never permanently flattened.
- Neon glow, disappearing ink, tape overlays with tap-to-reveal, straight-line and freehand tools, calligraphy and speed/taper options.
- Shape snapping on held strokes, including circles/squares/upright triangles, waves, parabolas, cubics, exponentials, logarithms, smooth curves, and function graphs.
- Circles drawn from their centre; rotation, line, and line-end snapping uses the chosen step (Off or 1°, 15°, 30°, 45°, 90°, and 180°).
- Ruler, whole-stroke/partial-stroke selection, move grip, readable selection contrast, finger-tap selection, and an eyedropper.
- Image cropping, hyperlinks, captions grouped with their image/shape, sticky notes, and selection/page clipping.
- Mixed portrait/landscape pages in one note; page borders, margins, and custom/named page sizes.
- **Insert space** on pages and infinite canvases, including splitting rooms and pushing content downward/outward. Fork changes match Sponka behaviour: room colour swatches, “Split items in half”, upward-drag opening, dashed room edges, and full-stroke/room/margin colour painting.
- **Omit** on paged notes: a hovering pen shows the cut line before touch, like Insert space, and dragging a vertical range collapses it behind a double-line marker while pulling following content up; hidden strokes, items, PDF background/text bands, and typed flow stay saved. Re-tapping the armed Omit tool opens its options for the marker band colour and whether crossed items are split in half (on by default) or kept whole. With the Omit tool armed, the marker shows a chevron to show/hide the omitted content in place (so it can be read and edited) and an × to remove the omission and restore it; tapping the marker also restores it. Blank room created by Insert space inside the range collapses with it and returns as inserted blank space when revealed or restored. The range, colour and shown/hidden state are saved with the note and undo/redo as one step.
- Tables with row/column controls, table-cell editing, and content selection.
- Markdown typing, code blocks with tree-sitter highlighting for bundled languages (C, C++, CSS, HTML, Java, JavaScript, Kotlin, Python, Bash, Go, Rust, PHP, Lua, TOML, YAML, JSON, XML, ASM, Diff, Dockerfile, TypeScript), and Helix-compatible theme import.
- LaTeX/math text in notes with a dedicated math keyboard, typed-math parsing, and a formula editor.
- Audio recording attached to notes, including synchronized ink replay and waveform/playback UI, plus fully local speech-to-text dictation and floating Markdown transcripts of stored recordings.
- 20+ built-in page templates, plus imported templates and image-derived page templates.
- Customisable themes, OLED/dark modes, accent controls, Material colour options, corner styles, and experimental liquid-glass chrome: Preferences → Appearance → Liquid glass turns note toolbars, in-window menus, side panels, and floating chrome into refractive glass that blurs and bends the page beneath it (Android 12+ blur; Android 13+ refraction with the AGSL shader), with an intensity slider and solid Home/canvas surfaces.

### PDF, reading, and export

- Import PDFs as annotated PDF-backed notes or as notes; PDF pages can be rendered and annotated with ink, shapes, text, highlights, underlines, strikeouts, comments, and links.
- PDF colour filters (invert, sepia, contrast, brightness, multiply, screen); photos/images can be kept out of colour inversion.
- PDF text search, table selection, link handling, page thumbnails, bookmarks, and optional heading-derived PDF bookmarks.
- Real vector PDF export with selectable text, links, and bookmarks; multi-page export runs in a foreground service.
- Reader mode that locks a note to navigation, search, and zoom; optional read-only reader for Markdown, DOCX, PPTX, XLSX, CSV, and PDF files, with conversion to editable notes.
- Split view for two notes side by side with shared or independently configured toolbars.

### Stylus support

Polars keeps generic Android stylus handling plus device-specific button handling configured under Preferences → Pen/Stylus:

- **Samsung S Pen:** hold button activates a tool.
- **OnePlus Stylo:** hold and click actions.
- **Xiaomi Focus Pen Pro:** pinch treated as hold; click action.
- **Redmi Smart Pen:** two side buttons with separate actions.
- **Positivo Vision Pen:** two hold buttons with tool actions.
- **Honor Magic-Pencil 4s:** click action.
- **Huawei M-Pencil 3:** barrel double-tap action.
- **Lenovo Tab Pen Plus:** click action.
- Guided stylus-offset calibration is available for parallax correction; measured shifts can also be entered manually.
- Generic pen button hold/hover, side-button taps, stylus double-tap, two-/three-/four-finger taps, volume-key page turning, and finger-draw/pan modes are configurable.
- **Onyx BOOX low-latency path:** on supported Onyx e-ink devices, strokes can bypass part of Android's input stack through the vendored Onyx SDK and draw in the hardware A2 waveform.
- **Standard low-latency path:** on other devices, Jetpack motion prediction and front-buffered wet ink reduce tip lag and degrade gracefully when unavailable.

### Organising notes

- SAF file explorer with grid, gallery, list, column, and timeline views; per-folder view memory; date styles; folder counts; extension display; dot-file hiding; and tap-to-preview.
- Pinned items, Recent, Trash with configurable retention, note links, backlinks, and a link graph. Note-link buttons on pages wrap and centre their full label and page summary, scaling both together so resizing or editing text never clips or misaligns it. Self-links can target a picked page coordinate with the pan/zoom marker picker, long-press insertion anchors to the page where requested, and back navigation is shared across self note links and PDF clickable links so Back returns through the visited locations in order.
- Full-text search across notes, annotations, metadata, and keywords.
- Templates saved from the note menu and a searchable/grid-or-list template picker.

---

## Polars fork additions

These are features or behaviours introduced by the Android downstream fork, beyond stock xnotes.

**Documentation map:** the in-app **About → Wiki** is the complete user and technical manual, with localized pages under `app/src/main/assets/wiki/`. Start with the consolidated [What’s new since the last push](app/src/main/assets/wiki/en/whats-new.md) feature inventory, then read [Notes, drawing, and pages](app/src/main/assets/wiki/en/notes-and-drawing.md), [Tables and data](app/src/main/assets/wiki/en/tables-and-data.md), [Math Studio and Calculator](app/src/main/assets/wiki/en/math-studio.md), [Python Notebook](app/src/main/assets/wiki/en/python-notebook.md), [Study, OCR, handwriting, and AI](app/src/main/assets/wiki/en/study-ai.md), [LLM chat and VLM Math Studio tools](app/src/main/assets/wiki/en/llm-and-vlm-tools.md), [Home, files, imports, and exports](app/src/main/assets/wiki/en/home-and-files.md), [Sync, security, backups, and updates](app/src/main/assets/wiki/en/sync-security.md), [Preferences reference](app/src/main/assets/wiki/en/preferences.md), and [Architecture and file formats](app/src/main/assets/wiki/en/architecture-and-formats.md). The expanded interactive tutorial teaches the same features hands-on.

### Exclusive Polars implementations

These are Polars-original implementations built for this fork rather than stock xnotes:

- **Omit:** on paged notes, a hovering pen previews the cut line and dragging a vertical range hides it behind a double-line marker, collapsing the page upward below it; options control the marker band colour and whether crossed ink and pictures are split in half or kept whole. Hidden items, PDF content, flow text, and inserted-space blank bands (restored on reveal) remain in the saved note. While the Omit tool is armed, the marker shows a chevron to expand/collapse the omitted content in place for reading and an × to remove the omission; tapping the marker also restores it. The saved note keeps the omission, colour, and whether it is shown.
- **Thickness tool:** a customisable **Thickness** toolbar item (next to the colour swatches on both bars) shows four editable thickness presets and a follow toggle. Re-tap the armed preset to edit it, tap another to arm it, or drag a preset onto a line or the selection to restyle stroke width as one undo step with a live preview. The follow toggle makes pens, highlighter, eraser and shape share the armed preset (and shows "Following the toolbar thickness" in per-tool width popups); long-press it to choose which tool groups follow. Presets, active preset, follow mode and follow set persist in settings and backups.
- **Pixel painting:** the explorer's **New Painting** action creates a `.pcanva` painting (screen, 2048×2048 or 4096×4096) that opens in a full-screen pixel editor. It includes brush presets with previews, size/opacity/stabilization/pressure, smudge, soft/hard eraser, bucket fill, eyedropper, shapes from the existing shape picker, hold-to-snap recognition, and rectangle/lasso selection with move, scale and rotate. Layers offer add, rename, visibility, opacity, blend modes, alpha lock, clipping masks, duplicate, merge down, clear, flip, reorder and delete with scope-wide undo/redo. The **Reference images** menu opens a painted reference picture in a floating, movable, resizable window or places an image as an editor-only background reference layer (stored with the painting but omitted from exports and thumbnails). Paintings stay inside our native `.pnote`/`.pcanva` formats as a `paint` item (with standard stored PNG assets) rather than a new `.spkp` container; the tiled pure-Kotlin engine allocates 512 px tiles sparsely, copy-on-writes only touched tiles for O(touched tiles) undo, culls drawing to visible tiles, validates dimensions/layer count/asset names, and autosaves 1.2 s after edits and on close. Paintings open through fast sampled previews that refine in the background, show the cached explorer preview while loading, decode visible tile rows in batched regions with active-layer priority, progressively overlay crisp tiles over the preview fallback, and patch only dirty preview rectangles during live strokes for responsive high-DPI painting.
- **Ink layers:** both paged notes (`.pnote`) and infinite canvases (`.pcanva`) support user-controlled ink layers with the same themed manager UI. The **Layers** toolbar item opens the **Layers** side-panel tab on notes and a sheet on canvases. Create, rename, activate, hide/show, lock/unlock, reorder, duplicate, merge, delete (with confirmation and undo), and move the selected items to another layer. Layers span the whole document and keep stable IDs; every layer action and selection move is one undoable step. Hidden layers are omitted from rendering, hit-testing, erasing, thumbnails and PDF/`.sdocx` exports; locked or hidden layers block new drawing/editing and explain why. Tape and audio recordings stay above all layers, and page paper images remain at the bottom. Layers serialize as optional `layers` / `active_layer` manifest keys and per-item `layer` only when non-zero, so old single-layer files keep their exact bytes and remain readable. The default single-layer path keeps its original constant-time and zero-per-frame-overhead behaviour.
- **Task manager, agenda and calendar dashboard:** a local-first **Calendar** entry in the sidebar provides a month calendar plus day/week agenda views, priority badges with colours and tags, filters (**All**, **Calendar-Synced**, **Local Rich Tasks**, **By Priority**), date/time selection, a voice-enabled quick-add/composer, and an interactive flow/dependency graph linking tasks to dates, notes, files and external links. Tasks are either global/agenda scope or file-level scope attached to note metadata in the hidden `.xnote/metadata.json` sidecar (never mixed into the note body); creating a Calendar TODO linked to a note injects it into that file's metadata and editing, checking, toggling or deleting either side updates the other; sidecar metadata is preserved on save/export/sync and sharing/exporting a note prompts whether to include attached TODOs (Markdown/LaTeX appendix, `todos.json` inside `.pnote`/`.sdocx` bundles) or strip them. The composer's **Sync with Google Calendar** toggle dynamically hides local-only rich fields (Markdown checklists, `[[Note]]` links, local file refs) and constrains the payload; each actionable task/checkbox becomes its own Google event. Storage is an indexed Room database (task_id, note_id, due epoch timestamp; O(log N) date-range and file lookups without scanning note files); tasks linked to locked encrypted folders are hidden and their fields are encrypted in the database, while metadata mutations (`CREATE`, `UPDATE`, `DELETE`, `TOGGLE_COMPLETE`) queue atomically and drain in one background batch on unlock. Optional **Google Calendar** two-way sync is disabled by default, uses OAuth 2.0 with app/byo credentials (`calendar.client.*` or the Drive client with the Calendar API enabled), `calendar.events` scope, `syncToken` incremental sync, stored `google_event_id`/`etag`/`last_synced_at`, and strictly **Google wins** conflict resolution that propagates remote changes back into linked note metadata or the locked-vault queue. A customizable tab-bar **Note TODOs** action opens a bottom sheet with the current note's TODOs first, then today's Calendar TODOs. Optional **Background Sync & Alarms** (off by default; zero drain when off) schedules exact `AlarmManager` due reminders with a custom sound and notification actions (**Done**, **Snooze 15 min**, **Open linked note**), re-arms after boot, and runs periodic WorkManager sync. LLM tools `create_calendar_event`, `create_rich_todo`, `query_todos` and `update_todo_status` are governed by the existing Allow/Ask/Deny VLM policy system, and task composer/quick-add reuse on-device dictation. **Preferences → Device** adds **Export Tasks** / **Import Tasks** beside settings backup/restore (JSON or password-encrypted PBKDF2 + AES-GCM archive, conflict-safe merge that keeps local-only tasks) and includes tasks in the settings ZIP backup (task database itself stays excluded from Android Auto Backup like other local indexes; use task/settings backups to move tasks); task preferences add background/alarm, sound and Google Calendar controls.
- **Local speech to text (dictation and audio transcripts):** optional on-device **Whisper Tiny** (quantized ONNX encoder/decoder converted by Xenova) runs with the bundled ONNX Runtime and never sends audio, recordings, or transcript text to third parties. A microphone button in the text format bar (paged note Markdown flow and text boxes), the text style bar (canvas/note text boxes and labels), and the LLM chat prompt records dictation to one private temporary PCM file under `cache/dictation/`; that file is deleted immediately after local conversion (or cancellation/failure), and dictation is cancelled with cleanup when the app stops. Existing **Record audio** recordings and attachments stay permanently stored in the note with their original encoding, playback, and stroke-sync data unchanged; selecting an audio pill and choosing **Transcribe** (or the transcribe button in the player) decodes the file locally on the fly and opens a draggable/resizable floating **Transcript** pane that renders Markdown, offers **Copy transcript**, and **Place in canvas as Markdown** (typed as native rich flow text on as many new pages as needed in paged notes, or as a native Markdown text box on an infinite canvas; undoable). Completed transcripts are stored on the audio item in the note/canvas manifest (and cached for the app session), so opening the transcript again needs no re-transcription; they can be regenerated at any time from the preserved audio with **Transcribe again**. Long-audio transcription trims silence, skips unreliable/no-speech chunks with confidence and compression checks, drops repeated hallucination chunks, avoids repeat loops, and shows percentage progress. The optional model (~42 MB, 3 files: encoder, merged decoder, vocab) is downloaded only when requested from a pinned `Xenova/whisper-tiny` Hugging Face revision with exact byte sizes and SHA-256 verification, then works offline; download/remove it in **Preferences → OCR → Speech to text**. ONNX Runtime telemetry is disabled at app startup.
- **Math Studio:** a full-screen, theme-aware mathematics workspace opened from the Math Studio toolbar item, arranged with Sponka-style rounded sheet cards and wrapped option chips so every tab, plot mode and control stays visible and consistent across panes. It includes a keypad calculator with variables, DEG/RAD, resend-to-units, a full-screen history sheet on narrow screens and a header Reference shortcut; a searchable reference with visible category chips and distinct constant/function cards; and wider graph controls in a dedicated scrollable control panel beside or below plots. Each note remembers its own workspace snapshot across close/reopen and export, and selected formulas, text/flow expressions, or recognised handwriting can be sent directly to Symbolic calculus, the Solver, a 2D/3D plot, or the Data lab. Graphs, animation frames, and LaTeX results insert back onto the current page or canvas.
  - **Calculator:** complex arithmetic, named variables, `ans`, DEG/RAD modes, chained evaluation after `=`, and bounded evaluation history (up to 60 entries).
  - **Solver:** LaTeX or plain expression entry through the maths keyboard with Auto/Symbolic/Numeric methods for evaluation, simplification, derivatives, indefinite and definite integrals, limits, Taylor expansion, equation solving, ODEs, and Monte Carlo estimation.
  - **Graph 2D:** Cartesian, polar, parametric, implicit-contour, and complex-domain plots with multiple curves, per-curve colour/visibility/domains, pan/zoom, grid, animation, and insertable PNG frames.
  - **Graph 3D:** Cartesian, cylindrical, spherical, parametric, implicit, and complex-component surfaces with orbit controls, resolution and domain controls, per-surface styling, animation, and insertable images.
  - **Fields:** 2D and 3D scalar/vector fields with density, level and probe tools, path and surface probes, colour maps, value colouring, animation, and insertable images.
  - **Calculus:** adaptive Simpson, Gauss–Legendre and Romberg integration, finite-difference/richardson derivatives, bisection/Newton/secant root finding, Euler/RK4/RK45 ODE solving, limits, series partial sums, gradients, divergence, curl, and Laplacian.
  - **Symbolic:** simplification, expansion, differentiation, integration, limits, Taylor expansion, equation solving, and polynomial root finding in the complex plane.
  - **Data lab:** paste/import numeric columns, multiple series, x/y error bars, points/lines/fills/tangents, splines, linear/polynomial/exponential/logarithmic/power/Gaussian fits, smoothing, linear/log/power scales, domains/ticks/palettes, and table-to-Data-lab transfer.
  - **Matrix:** any number of automatically named (renamable) complex matrices with editable cells, row/column steppers and row/column permutation menus; expression line supporting `A^3 + B - C*(D+E^9)`, `*`, `+`, `-`, `/`, integer powers, `det`, `inv`, `transpose`, `rank`, `trace`, `rref`, `ref`, `adj`, cofactors/minors, `charpoly`, `eigenvalues`, `eigenvectors`, `eigen`, `lu`, `qr`, `chol`, `SVD`/`SDV`, `singularValues`, `svdU/S/Vh`, `exp(A,n)` Taylor series, `solve`/`pinv`, `diag`, `identity`, `zeros`, `ones`, swaps, `dot` and `norm`; decimal/fraction display, clipboard/CSV/TSV/table import, row/column vectors keeping their orientation, and per-note/per-instance isolation. **Insert result** places a matrix on the active note/canvas as a native table, a scalar as a number, and multi-part results (LU/SVD/eigen/QR bundles) as labelled native tables/numbers stacked as one selection; the same action is exposed as `math_matrix_insert_result`.
  - **Python Notebook:** a full on-demand Jupyter-style notebook: code and Markdown cells (headings, lists, quotes, fenced code, inline bold/italic/code with preview and edit toggle), `In [n]:` / `Out [n]:`, automatic final-expression display, `display()` for multiple rich outputs, stdout/stderr, SymPy LaTeX, capped Polars/DataFrame table previews, headless Agg Matplotlib plots, Pillow image outputs, and lightweight line magics (`%pwd`, `%ls`, `%who`, `%whos`, `%reset`, `%matplotlib`, `%version`, `%pip`). The toolbar provides **Run all**, **Interrupt**, **Restart**, **Restart & run all**, **Clear outputs**, **Import .ipynb**, **Export .ipynb**, **Packages**, and **Shut down session**; every cell has run/stop, add above/below, move up/down, duplicate, clear output, Markdown/code conversion, stylus/finger handwriting-to-code and delete actions. Jupyter `.ipynb` notebooks import/export directly in the Python pane: import validates nbformat 4 (16 MiB, 500 cells and 64 outputs per cell limits), keeps code/Markdown sources, execution counts, streams, errors/tracebacks and rich outputs, replaces cells only after a successful parse, and never starts the engine; export writes valid nbformat 4.5 JSON with text, LaTeX, Markdown, image and table outputs (table metadata round-trips in `metadata.xnotes`) using the sanitized note title as filename. Sandbox files and variable state are not embedded in `.ipynb` exports. Each note and each Math Studio instance gets an isolated logical kernel (namespace, execution queue, counters and working directory) inside one shared Chaquopy runtime, so variables never collide across notes. The runtime is completely dormant at app launch, and opening the Python tab does **not** start it: the pane registers the session and restores sandbox files only, while the engine boots when you press **Start engine** or an approved canvas/VLM Python tool runs. **Power engine** / **Stop engine** clears all namespaces and figures, unloads bundled and managed third-party modules, trims the heap, stops foreground/polling work and resets metrics to zero, so an idle shut-down engine performs no background work. The pane has a **Sandbox Files** chip bar and import sheet for CSV, TXT, JSON and images; imported files are copied into the note's private sandbox and work with relative paths (`open("data.csv")`, `pl.read_csv("data.csv")`, `plt.savefig("plot.png")`); sandbox-local absolute paths also work so scientific libraries that canonicalise paths (e.g. Pillow/Matplotlib saving images) succeed, while paths outside the session sandbox and parent traversal raise `PermissionError`. Cells can also access the public internet through a strict network guard: outbound HTTPS on TCP port 443 only, to public-unicast IPv4/IPv6 addresses only, with TLS certificate verification using Chaquopy's bundled CA store; Python client SSL contexts that disable certificate or hostname verification are rejected. Plain HTTP, other ports, loopback/private/LAN/CGNAT/link-local/multicast/reserved/site-local/IPv6-transition addresses, UDP/raw/datagram sockets, `bind`/`listen`/`accept`, `sendto`/`sendmsg` and direct `_socket` hostname connects are blocked; `urllib`, `http.client`, `socket.create_connection` and optional installable HTTP clients resolve hostnames through the guarded connect path. A cell can download an online image or API response directly into its sandbox (`urllib.request.urlretrieve("https://example.com/image.png", "image.png")`), where it appears in Sandbox Files and the note snapshot under the existing scan limits. Sandbox refreshes are metadata-first and incremental (only changed files are re-read), with strict limits (32 scanned files, 8 MiB per scanned file, 32 MiB total). Noisy third-party deprecation warnings (such as Matplotlib 3.6 with pyparsing 3.x) are filtered so imports produce clean output. It also includes a variable inspector, rich output cards and native **Place** actions: Markdown becomes a rich text box, text/LaTeX becomes editable boxes/formulas, vectors/matrices/tensors and Polars/NumPy/Python tables become native tables, and Matplotlib/Pillow/sandbox images become resizable image items on paged notes and infinite canvases. Cells, code, kinds, cached outputs, variable summaries and sandbox files are serialized in the note bundle (`math_studio` JSON or an instance's `math_json`) and restored/rendered without starting Python; recipients can re-run cells with relative sandbox paths intact.
  - **Python package manager:** a searchable **Packages** screen with All/Installed/Updates filters, cached catalog metadata, refresh/update-all, and per-package Install / Update / Uninstall actions. Only an allowlisted catalog of pure-Python packages from PyPI is accepted; wheels must be `py3-none-any`, come over HTTPS from `pypi.org`/`files.pythonhosted.org`, match the SHA-256 digest published by PyPI, and pass path-traversal, native-extension, per-file, total-size and file-count checks before staged transactional extraction into app-private storage. Dependencies are resolved from wheel metadata with environment-marker support and must also come from the trusted catalog; bundled NumPy/SciPy/SymPy/Matplotlib/Pillow/Polars/Manim/Manim Physics/Qiskit/Qiskit Aer remain read-only and installed by default. Installed packages are added to the kernel import path and live-reloaded without restarting the notebook.
  - **Bundled scientific stack:** Chaquopy 17.2.0 is configured for `arm64-v8a` only with Python 3.10 and pinned Android wheels for NumPy 1.23.3, SciPy 1.8.1, SymPy 1.12.1, Matplotlib 3.6.0 (headless Agg) and Pillow 11.0.0. Native Polars and Manim (Cairo/Pango/ModernGL/Skia) have no Android wheels, so dependency-free compatibility modules are bundled in `app/src/main/python/`: `polars.py` implements `DataFrame`, `Series`, expressions, grouping, joins, CSV/JSON I/O and the same result-card rendering (`import polars as pl`), and `manim.py` is installed by default as the bundled `manim` package (`xnotes-manim-compat-1`) implementing common Manim mobjects, text/MathTex, axes/graphs, ValueTracker, animations and `Scene`/`ThreeDScene` with Matplotlib/Pillow PNG + animated-GIF rendering into the sandbox and notebook previews, and `manim_physics.py` is installed by default as the bundled `manim-physics` package (`xnotes-manim-physics-compat-1`) implementing common `manim_physics` charges, electric/magnetic fields, wires, optics (`Lens`/`Ray`), radial/linear/standing waves, pendulums and rigid-body `SpaceScene` physics without pymunk/shapely/native dependencies. `qiskit/` and `qiskit_aer/` are bundled by default as `qiskit` 1.3.0 and `qiskit-aer` 0.15.0: QuantumCircuit/registers/parameters, standard gates, Statevector/Operator/DensityMatrix, AerSimulator/Aer/BasicAer/execute/transpile, OpenQASM 2 import/export, QFT/ansatz library, Sampler/Estimator primitives, and plotting helpers, all on NumPy without native/Rust Android wheels. The trusted package catalog also includes pure-Python installable quantum/science packages such as `qiskit-algorithms`, `qiskit-dynamics`, `qiskit-qasm3-import`, `openqasm3`, `pint`, `uncertainties`, `control`, `simpy`, `mpmath`, `pyomo`, `plotly`, `emcee`, `corner`, `dynesty`, `ase`, `periodictable`, `chemparse`, `skyfield`, `imageio`, `scikit-fuzzy` and `pygad`, with their pure-Python dependencies. Cells may import `subprocess` for compatibility, but process creation remains blocked by the kernel guard. All heavy packages are imported lazily by cells.
  - **Compute & Process Manager:** a live engine/badge button pinned in the tab bar shows engine state, active-task count, Python version/module count and live RSS memory and opens a popover on tablets or a bottom sheet on phones. It has a master shut-down switch, an optional 15-minute idle-kernel auto-reclaim toggle, and one row per note kernel with status, per-note **Allow background execution** switch, start/wake, stop/cancel task, restart/clear memory and shut-down session controls. Opted-in background runs show an ongoing foreground-service notification whose exact action is **Stop**. All interpreter execution is serialized through the central scheduler, and each execution is bound to its note's sandbox; cancellation raises `KeyboardInterrupt` in the running cell.
  - **Units and Reference:** exact-definition unit conversion with equivalent-unit listing and a searchable function/constant catalogue that inserts entries into the calculator; a calculator result can seed the unit converter.
  - **Maths keyboard:** Greek letters, operators and LaTeX templates for Solver/calculator entry, plus plain-text-to-LaTeX equation entry.
- **Floating Lean 4 Math Studio:** a movable, resizable, minimizable overlay launched from the toolbar `λ` button. It provides Lean 4 syntax highlighting, Unicode math shortcuts, multi-file projects persisted in the note archive, a canvas status anchor card (✅ Verified / ⚠ sorry / ❌ Error), an offline-capable editor, and a live Infoview backed by a user-configured remote/self-hosted Lean 4 LSP WebSocket bridge (`wss://`, or loopback `ws://localhost`) with goals, diagnostics and clean session teardown on minimize/close. The studio uses an IDE-style responsive layout with a dedicated Explorer sidebar (projects on top, active project files below, new/import/rename/duplicate/copy/paste/move/reorder/delete actions, per-file menus and a cross-project file clipboard), a compact top toolbar with backend status, and adaptive Code/Infoview panes (side-by-side on wide windows, tabbed on narrow ones). The editor has block-aware auto-indent, line:column readout, font-size controls and clickable diagnostics that jump the caret. A Backend dialog configures either **Companion PC / cloud** (`wss://` lean4web/LSP bridge or loopback port-forward) or **On-device offline**, with a hybrid built-in runtime when `liblean.so` + Core/Std `.olean` files are packaged (`lean --server` bridged over a token-protected loopback WebSocket, no server/network), falling back to a Termux + proot loopback endpoint on `ws://127.0.0.1`; the online playground is not included. Projects can insert linked Markdown + LaTeX theorem blocks and syntax-highlighted proof/goal snapshot images onto the canvas, export standalone minimal `lake` project ZIPs, and optionally append full `.lean` sources to PDF/Markdown/LaTeX exports through an export modal choice. Files are stored in the note manifest (`lean_projects`) with toolchain and backend metadata and survive copy/export/import; anchors persist as native canvas items.
- **Secure LLM/VLM Math Studio tools, policies, and rich chat rendering:** the chatbot can call 39 Math Studio tools spanning Calculator, Solver, 2D/3D graphs, Fields, Calculus, Symbolic, Units, Data lab, Matrix, Python Notebook, catalogue search, tab switching, and instance management (`math_studio_create_instance`, `math_studio_list_instances`). Every tool has its own **Allow / Ask / Deny** policy under **Preferences → VLM policies** (default **Ask**). An Ask approval opens a mandatory app-wide dialog showing the pane, tool name, description, exact arguments, and—when present—the Python `code` argument separately in a syntax-highlighted, copyable code block, with Allow/Deny buttons; it appears even when the floating chat pane is closed or the request runs in a background tab, requests queue one prompt at a time, and outside taps/Back cannot dismiss it (only an explicit Allow or Deny answers it). Deny blocks execution and reports the refusal to the model. Tool calls run on the main thread against live or restored workspace state, persist their results like user edits, and return real structured results to the model. Chat responses render Markdown prose, centered/responsive LaTeX `$...$`, `$$...$$`, `\(...\)`, and `\[...\]` equations sized to body text and available width, and fenced code blocks with language labels, syntax colors, a copy button, and internal horizontal/vertical scrolling capped at 360 dp so long code never covers the answer. The floating pane supports multiple named chats per note, page attachments (>5 pages combined as one PDF), language-matched replies, token-saving RAG/lazy `read_note`/rolling summaries/image extraction, and background continuation across tab switches.
- **Math Studio instance:** **Insert → Math Studio instance** pins a movable 48 px rounded calculator-note icon onto a paged note or infinite canvas. The icon can be named and recoloured from six palette colours (not resized), and tapping it or choosing **Open Math Studio** from the selection menu opens its own full-screen workspace. Every instance stores a complete private snapshot (every tab, including its own Matrix workspace and its own Python Notebook cells, cached outputs, variables and sandbox files) inside its document item (`math_instance` / `studioJson`), while the regular Math Studio stores its separate snapshot on the note. A brand-new instance starts empty and never inherits or shares data with the regular studio or another instance; each instance's Python kernel uses its own isolated namespace, execution counters and sandbox directory. When powered by the LLM/VLM, the default behaviour is to create a new instance with a task-specific descriptive name (for example “Projectile Motion” or “Sine Wave Plot”), place its button near the view centre while avoiding stacking, and save all calculations, graphs, matrices, data, and Python cells/outputs into it; related tool calls in the same request reuse that instance unless the model creates another or targets an existing one with `instance_id`/`instance_name`. Deleting an item closes its workspace if open, and reopening Math Studio restores the saved pane synchronously before the first frame.
- **Scan pages:** multi-page document scanning from **Insert → Scan pages** or a long-press on a note page/canvas point. Add pages by camera or image import, auto-detect the page quad or drag the four corners with a magnifier, and tune each page with Original, Grey, Ink, or Enhanced filters, brightness/contrast sliders, and 90° rotation against a live preview. Reorder or delete pages, then insert all pages into the current paged note or infinite canvas, where they arrive as filtered images cascading from the chosen point. The separate **Trace from camera** capture dialog uses the same corner de-warping and can save a filtered scan as a new note or hand it to **Trace scan into strokes**.
- **Sticky note:** a post-it canvas item on paged notes and infinite canvases, inserted from **Insert → Sticky note** or a long-press at a page/canvas point. Expanded paper holds multi-line typed text plus freehand ink clipped to the sheet, with a fold corner, collapse control, paper-colour dot/full colour picker, and six preset paper colours (yellow, pink, green, blue, orange, purple). Resize the paper (ink scales with it), collapse it to a 36 px icon, reopen or edit it from tap/selection menu, and move, copy, lock, or delete it like other items; freehand eraser strokes do not erase it.
- **Text to handwriting:** **Insert → Text to handwriting** on paged notes converts typed text, the selected text box, an imported TXT/Markdown/LaTeX file, or a PDF into handwriting on the page. Markdown and LaTeX preserve headings, lists, inline/display maths (as editable math boxes), tables (as editable tables), and code blocks; body text becomes solid vector glyph shapes from the handwriting font outline. Choose 12–32 pt hand size, optionally replace the selected text box, and flow long content onto appended fresh pages as one undoable edit. PDF import handles up to 100 pages: text-layer pages become handwriting/maths/table layout, image-only pages are traced into pen strokes, and unreadable pages are reported.
- **Trace scan into strokes:** converts a photo, scan image, or PDF of handwritten or printed paper into a new editable `.pnote` of real pressure-sensitive pen strokes, discarding the scanned background. The dialog offers a live black-on-white edge preview, PDF page selection, crop margins, quarter-turn plus ±15° fine rotation, brightness/contrast, auto/Sauvola local or manual threshold, auto-enhance, light-on-dark inversion, speckle cleanup, ruled-line removal, handwriting/printed-text content modes, ink colour/width, and note naming. Multi-page PDFs support per-page custom settings or one recipe applied to every page; optional **Tune with AI** asks the configured background vision model for per-page trace parameters and applies the answer as a manual-threshold, no-auto-enhance recipe. Each traced source page becomes one note page sized to its aspect ratio, with pressure sampled from stroke radius, single-point dots preserved, and no scan background left behind.
- **Convert handwritten to LaTeX:** from a note's explorer overflow menu, renders the whole paged note to a temporary PDF, rasterizes each page (long edge up to 1600 px), and asks the configured Reasoning default vision model to transcribe it as plain LaTeX body text. Drawings, graphs, doodles, and crossings-out are ignored; body text is plain handwriting, inline maths is `$...$`, display maths is `\[...\]`, and only basic LaTeX commands are requested. Output is sanitized to strip code fences, echoed document preambles, package imports, and non-article wrappers (`\text` is rewritten to `\mathrm`), assembled as a bare `\documentclass{article}` document with `\newpage` between non-empty pages, and saved through Android's create-document picker as `<name>.tex`, with progress and cancel support. It requires a configured Reasoning model and does not run on infinite canvases.
- **Convert handwritten to Markdown:** the same whole-note vision pipeline and Reasoning default model, but prompted for Markdown headings, lists, and tables where the page layout shows them, with `$...$` inline and `\[...\]` display maths and drawings ignored. Code fences are stripped, pages are joined with invisible `<!-- Page N -->` markers, empty pages are skipped, and the result is saved as `<name>.md` through the create-document picker with progress/cancel support; paged notes only.

### Workspace, navigation, and UI

- **Persistent browser-style tabs:** multiple notes open at once with per-tab history/view state, optional open-in-tabs, tab memory budget, LRU unloading with a restore warning, and split-view tabs.
- **First-run setup, interactive tutorial, and Markdown wiki:** fresh installs walk through a Sponka-style setup guide (quick or full) for notes storage, appearance, writing defaults, imports, updates, and optional services, and the interactive tutorial starts immediately when setup finishes. The tutorial is a modal, spotlight-guided walkthrough that points at real on-screen controls: Home and note tiles with the note ⋮/long-press menu; a temporary practice note with live hands-on steps for drawing, undo, colour, highlighter, eraser, shapes, drawing a real table, zoom, selection and typed text; the Preferences sheet with its search field and every category, including LLM providers, token-saving options, VLM Allow/Ask/Deny tool policies, encryption and device settings; encrypted-folder and OpenPGP demonstrations; Math Studio’s tabs, Calculator, 2D graphs, Matrix result placement, Python Notebook (including the dormant Start engine state), named instances, and LLM automation; a practice canvas; and the expanded LLM chat stops covering model choice, conversation history/AI naming, page attachments/RAG, rich replies and Math Studio tools. It restores temporary preferences and discards practice files when finished; **About → Interactive tutorial** reopens it at any time. **About → Wiki** renders a deeply expanded, linked technical Markdown guide inside the app: Notes/drawing/pages, Home/files/imports/exports, Tables and data, Math Studio (Calculator, Solver, graphs, Fields, Calculus, Symbolic, Units, Matrix, Python, instances), Python Notebook/compute/package manager/sandbox, Study/OCR/handwriting/AI, LLM chat and the complete VLM Math Studio tool/policy reference, Preferences, Sync/security/backups/updates, and Architecture/file formats. Action links open Preferences, replay setup, or start the tutorial without touching notes.
- **Built-in launcher icons:** Appearance → App icon offers the Classic polygon bear plus nine built-in atom variants (Blue, Green, Inverse, Orange, Pink, Purple, Red, Solid, Yellow), each backed by a real manifest activity alias. Source favicon packs live under `assets/icons/` and are converted to Android adaptive/legacy layers with `scripts/convert_icon_zips.py` (requires `rsvg-convert`).
- **Whole-strip Tabs toggle:** the Tabs toolbar button hides or restores the complete tab/tray strip instead of leaving an empty bar.
- **Configurable workspace toolbars:** dock on any edge, float over content, choose compact/regular/comfortable sizes, share a split toolbar, and customise which items appear. **Preferences → Toolbar** shows a live preview of the current Polars Notes or Polars Canvas toolbar, and **Configure toolbars** opens a two-pane studio with a scalable device preview, focused Bar, Size & position, and Elements tabs, searchable tool categories with plain-language descriptions, drag-and-drop sections/lanes, and Polars-branded saved workspaces and templates; there are no duplicate Tools settings pages.
- **Configurable selection bar, 3-dot menu, and tab bar:** Preferences → Toolbar → **Selection and tab bars** lets you tap actions/tools to show or hide them and long-press to drag them between the floating selection bar and its 3-dot menu (including audio rename/save/share/unlink, captions, labels, links, grouping, and the other selection actions) or to reorder tab bar tools on each side. The tab bar can also hold the **Home/back** (`<`) and **Side panel** buttons to the left of the open tabs, and **Preferences**, **Settings**, **Cast**, **Timer/Pomodoro/Stopwatch**, and **Time with Battery** to the right, so those controls can be removed from the main toolbar without being lost. A fresh install starts with **Home**, **Side panel**, **Settings**, **Cast**, and **Time** with **Battery** in that order; **Preferences** and the timers can be added from the **+** menu. The main toolbars keep their separate **Configure toolbars** screen.
- **Local-network cast:** enable the **Cast** tray tool from the tab bar's **+** menu or **Selection and tab bars**, then start it to serve the current page or live screen as MJPEG to a browser on another device on the same network (the popover shows the address and viewer count, with **Page**/**Screen** mode). The server runs only while cast is on and stops when the editor retires. Live strokes are captured and composited into both whole-page and screen frames while drawing, for paged notes and infinite canvases; infinite-canvas screen capture paints both GL layers before window chrome. Screen capture skips idle frames, overlaps the next capture with background JPEG encoding, wakes immediately on a new viewer or finished encode, and sends reusable buffers at a 1280 px long edge with adaptive JPEG quality (lowering quality when encoding runs slow, raising it when fast); still pages reuse their cached render without a full-page copy, and the MJPEG stream uses a buffered socket writer and no-delay TCP for smoother viewing. It uses plain unauthenticated HTTP on the LAN, so anyone on that network with the link can watch; use it only on a network you trust.
- **Floating sidebar/drawer:** reorganised sidebar with pinned notes, optional sections (Recent, Templates, Colours, Trash, Files, About, Sync, Companion), and a floating sheet on compact layouts. Drag/inset styling follows the Sponka layout.
- **Compact note menus:** grouped topic submenus in note overflow menus.
- **Sponka-style Insert sheet:** grouped cards and sliding sub-pages for image, camera, scan, paste, image page, sticky note, Math Studio instance, handwriting, stickers, note links, audio file, and recording.
- **Configurable Settings toolbar item** and Sponka-compatible settings panels for note/canvas options; Preferences remains fully categorized and all options remain editable.
- **Pencilcase:** a floating shelf of saved pen/highlighter/tool presets with rename, reorder, remove, edit, drag positioning, and width annotations (dot or number).
- **Zoom bar:** optional floating zoom bar and expanded zoom/limit controls.
- **Colour picker/swatch redesign:** segmented Swatches/Spectrum tabs, recent-colour row populated from recents and toolbar colours, colour matrix, saturation/value square and hue bar, previous/current footer, and contrast-aware selection rings.
- **Explorer colour presentation:** item colours are rendered as external borders; folder icons use the matching border colour while retaining selection tint. Explorer search also matches note keywords.
- **Reusable note templates:** save a note or canvas as a template and reuse it from the Templates sidebar/New note flow.
- **Expanded shape pages:** UML, Circuits, and Logic shape categories from Sponka, alongside the fork's function curves, smooth curve, tables, and added snap targets.
- **Complete Brazilian Portuguese UI:** `values-pt-rBR` covers the application, including fork-specific settings and dialogs.
- **Promoted/large sidebar and toolbar tiles:** Pen group labels stay on one line; UI sizing and spacing are tuned for tablet/desktop-like workflows.

### Import, conversion, and interoperability

- **Additional file import:** create notes from PDF, images, TXT, Markdown, RTF, HTML, EPUB, DOCX, XLSX, CSV, and Samsung Notes (`.sdocx`), including files shared from other apps.
- **Read-only reader and conversion:** open MD, DOCX, PPTX, XLSX, CSV, and PDF as read-only documents, then convert supported files to editable notes or export reader output to PDF.
- **Samsung Notes exchange:** import/export `.sdocx` structures including pages, ink, flattened shapes/tables, rich text, images, PDFs, voice memos, and nested sticky-note bundles where present. Typed notes stored only in `note.note` import as editable flow text with per-run colour/highlight/bold/italic/underline/strike and paragraph alignment/indent/list/heading (the note dimensions seed the pages); page text boxes keep per-character styling and per-paragraph alignment, and exports write both flow bodies and rich boxes back to native rich text. Voice memos resolve metadata for missing IDs/names/durations, prefer probed container durations with `mm:ss` fallback, and imported pages/items are isolated so one broken or unsupported object never drops the rest of the note. A `.sdocx` in the notes folder can be converted from the explorer.
- **Automatic PDF import:** when the browse root is scanned, every `.pdf` in that tree without a sibling `.pnote` of the same stem is imported silently as a PDF-backed note beside the source, with no dialog. Existing notes are the record of prior import, so the model is not duplicated. Manual imports follow the configured `ask` / keep-as-PDF / convert-to-note policy.
- **Automatic `.sdocx` import (opt-in):** **Preferences → Home → Trash and imports → Automatically import .sdocx files** scans the notes tree recursively when the app opens, when the folder changes, or when enabled, converts each `.sdocx` to a `.pnote` beside it, and permanently deletes each original only after the new note is written. Existing same-stem notes are left untouched and their `.sdocx` source is skipped; failed parses/writes keep the source for a later retry. Disabled by default; manual conversion from the explorer remains available when off.
- **Import into existing note / merge notes / add pages** from images/photos and other supported files.
- **Configurable PDF conversion:** PDF imports can remain PDF-backed notes or be converted to editable notes; import choice can be asked per import. Reader files are converted via print-to-PDF for fidelity before becoming notes.

### Mathematics, OCR, and data-analysis tools

- **Handwriting to text:** ML Kit on-device Digital Ink recognition converts selected handwriting to editable text; the BCP-47 recognition language is configurable (default `pt-BR`), with the model fetched on first use.
- **Handwriting to mathematics:** choose the formula recognizer in **Preferences → OCR**: **TexTeller 3.0 (default)**, **pix2text-mfr 1.5**, **PP-FormulaNet-L 1.0**, or a **Custom LLM API** (OpenAI-compatible URL, model, optional prompt, and API key stored in AndroidKeyStore-encrypted `SecureBlob`; includes a sample-formula Test button). The three optional on-device ONNX models convert selected handwriting into LaTeX, including stacked fractions, integrals, sums, roots, derivatives, multi-variable expressions, and Greek notation; they download only when chosen from pinned `NeDDy3z/Sponka-Math-Models` GitHub Releases (TexTeller 3.0: 318,241,812 bytes; pix2text-mfr 1.5: 119,650,191 bytes; PP-FormulaNet-L 1.0: 370,140,165 bytes) with per-file size + SHA-256 verification, then run offline with bundled ONNX Runtime. Without an installed/configured model, a built-in structural pass provides a basic fallback. Choosing the custom LLM sends the rendered handwriting PNG and prompt directly to the configured endpoint only when invoked.
- **LLM to Abstract:** generates an abstract and keywords in the app interface language using the Light default model. It samples at most four representative pages (both opening pages for cover/title/course/instructor details, a middle page, and the last page for longer works) at a bounded 768 px edge, renders them directly without exporting the whole book to PDF or looping over every page, and sends them together in one request with a bounded output budget. The prompt requires visible professor/instructor/lecturer/author names and specific book or lecture topics to appear in both the abstract and the keywords, with no invented names; the normalized result opens in the shared metadata editor for review before saving.
- **Named LLM profiles and role defaults:** save any number of named profiles for Gemini, OpenAI-compatible, Claude, or a custom OpenAI-format endpoint (Ollama, LM Studio, llama.cpp, etc.). Each profile stores provider, model, endpoint, and a separately stored API key; Light and Reasoning default profiles are independent. The built-in defaults use current GA free-tier-friendly models (Gemini `gemini-3.5-flash-lite`, OpenAI `gpt-6-luna`, Claude `claude-sonnet-5-5`); retired/quota-restricted model IDs saved by older builds migrate on load, while custom model IDs are preserved.
- **Floating LLM chat pane:** draggable and resizable floating pane (28%–100% of editor width and 35%–100% of editor height, with persisted size and position; preference-backed plus edge/corner drag handles). It opens on a separate chat list for each note or canvas, and choosing or creating a chat opens its conversation with per-chat messages, page selection, draft, rolling summary, automatic initial names (note-based, then refined from the first prompt), a rename dialog, a **Name with AI** action that asks the background (or selected) model for a title from the chat context, and delete. Multiple named chats live in the active app session and are kept per tab across tab switches, with in-flight replies and AI naming continuing in the background while another tab is open. Also includes page attachment specs (`1-10`, `1,3,5`, etc.), up to 10,000 selected pages, more than five pages sent as one PDF instead of individual images, current-page default, Markdown/LaTeX responses, and replies in the same language as the user's latest prompt regardless of note/attachment language.
- **Configurable token-saving optimisations:** RAG on/off, chunk size, top-K, embed-on-save, lazy note metadata plus `read_note` tool loading, verbatim history window, rolling summary, send active selection/paragraph only, one-time image OCR/visual-description extraction, history image stripping, maximum image edge (256–2048 px), low-detail image tiles, prompt caching, background model role, formatting trimming, maximum output tokens (128–8192), and chat pane width and height.
- **Local RAG index:** notes are chunked by headings/paragraphs and embedded with deterministic normalised hashed bag-of-words vectors (64 dimensions) in local SQLite; retrieval combines cosine similarity and token overlap. Encrypted-vault notes are excluded from embedding and link indexes.
- **Browser/vision-model integration:** the same client handles Gemini, OpenAI-compatible, and Anthropic-style chat/tool-call formats, with version-normalised endpoints (Gemini `x-goog-api-key` header, OpenAI `/v1/chat/completions`, Anthropic `/v1/messages` without duplicate `/v1`), low/disabled thinking effort to avoid empty or slow replies on thinking-by-default models, `max_completion_tokens` plus `reasoning_effort` for current OpenAI models, and preserved Anthropic thinking blocks across tool rounds. API keys never leave the private key store except in requests to the selected provider.

### Automatic updates

- **GitHub Releases update checker:** checks `https://api.github.com/repos/ResendeGHF/polars-notes/releases/latest` on launch when automatic updates are enabled.
- **Version comparison:** parses dotted numeric version components from the release tag and compares them with the installed `versionName`. When the names match, it compares the release's advertised build `versionCode` (`Version code: <N>` in the release body or a trailing `(<N>)` in the release title) against the installed package `versionCode`, so a `versionCode`-only minor refresh is offered without a new version or release.
- **Automatic APK download:** selects the first `.apk` asset in the release, downloads over HTTPS (following redirects, capped at 300 MiB) to `cache/updates/` using a filename that includes the advertised build code, and verifies the APK package name and advertised `versionCode` against the release metadata before offering installation.
- **Install prompt:** once downloaded, shows an “Update available” dialog with release notes and **Install update** / **Later** actions. Installation uses a `FileProvider` content URI and Android's package installer; if Android requires “install unknown apps” permission, the app opens that settings screen and resumes the pending install on return.
- **User control:** Preferences → About has an **Automatic updates** toggle (default on, persisted), a **Check for updates** button, progress/status feedback, and an **Install update** action when a downloaded APK is ready. Automatic checks run at most once per process. The in-app version is `1.0.04`; update APKs are offered when they carry a higher numeric `versionName`, or the same `versionName` with a strictly higher `versionCode`.

---

## Performance and algorithmic complexity reductions

Polars carries an extensive performance pass across the canvas, rendering caches, storage, text, PDF, explorer, sync, and LLM paths. The design goal is that interactive cost tracks the viewport, visible geometry, or changed region rather than the whole document, and that every cache is bounded.

- **Spatial indexing and viewport culling:** The infinite canvas uses a uniform hash grid over item paint bounds, keyed by packed cell coordinates so only occupied cells exist. Insert/remove is O(span) (O(1) for oversized items, which live in an identity set and are tested separately), viewport queries visit only the cells under the visible rectangle, and huge queries fall back to a bounded linear scan instead of walking millions of empty cells. The GL scene reuses its visible set when the viewport and revision are unchanged or still inside its hysteresis margin, skipping a full chunk walk, sort and dedupe; identity sets give O(1) lifted-item tests. Glow/halo layers, minimap dots and content bounds are revision-keyed and throttled instead of rebuilt every frame.
- **Lasso and band selection:** `SelectionMath` builds a uniform grid over lasso edge AABBs once per selection and uses per-edge bounding boxes, stamp-based deduplication and a reusable candidate buffer. A large lasso previously paid O(P) edge tests per item just to find the nearby edges; it now pays O(cells touched). Page bounds reject pages before their items are touched, plain strokes use allocation-free fast paths and cached bounds, and selection dashes are clipped to the viewport.
- **Incremental rasterization:** Paged layers are stored as full-width bands. Edits, undo and redo repair only the affected bands or dirty rectangle in place instead of re-rendering a whole page. Page caches are bounded by a memory budget (automatic: 12 screens capped at 1/16 RAM with a 64 MiB floor; manual: 32 MiB steps up to the smaller of 1/4 RAM and 1,024 MiB) shared by split panes, and evicted surfaces and bands are recycled immediately. Background workers skip queued ink/background builds made obsolete by a generation bump or keep-set change, so fresh pages are not starved behind stale encodes; sharp-viewport rebuilds use a sliding 90 ms settle debounce.
- **Live ink and drags:** Wet-ink runs accumulate and upload incrementally on the front buffer; highlighter ribbons, settled stroke segments and transformed geometry are cached instead of retessellated per frame. Drags and handles move geometry through GPU transforms, coalesce repeated tail/transform edits, and re-mesh only the moving tail. Infinite-canvas LOD refines visible strokes in bounded batches after zoom settles.
- **Stroke representation, autosave, and undo:** Stroke samples live in packed float arrays relative to a stroke-local origin, so translation is O(1) and cached geometry/bounds survive moves. Eraser tests use bounding-box rejects, compare in offset space and allocate fragments only when a stroke is actually cut. Autosave snapshots share item references (O(items) pointers instead of copying O(samples) floats), skip encoding when content is unchanged, and stream manifests; settings/view-state writes run latest-wins off the UI thread. Undo/redo fingerprints and sync snapshots are gated on an attached peer, keeping the offline path O(touched) rather than O(note).
- **Text layout and reflow:** Editable native text shares one `StaticLayout` between measurement and outline extraction, caches glyph contours under bounded LRU budgets (200,000 weighted characters and about 8 MiB), reuses unchanged line/range contours, and reuses meshes on rigid move/rotate. Rich flow text boxes use the shared flow layout engine and rasterise off-thread into bounded bitmap quads; moves and rotations relocate the cached quad and zoom refinement runs at 1×/2×/4× density tiers after the view settles. Infinite reflow runs off-thread against detached snapshots with one pending request and rejects stale revisions. Selection chrome is viewport-clipped: the tall-selection benchmark recorded in `docs/text-reflow-performance.md` went from 41,189 to 649 outline vertices and from 28.22 ms to 0.38 ms median construction (an isolated device measurement, not an FPS claim).
- **Images, PDFs, and thumbnails:** Image decoding uses bounded byte/count LRUs (bitmap cache capped at the smaller of heap/6 and 96 MiB), power-of-two SVG buckets, a shared raster/vector bitmap cache, viewport-sized SVG slices and scaled decodes, with memory-pressure trimming. PDFium decoded-picture reuse now checks whether a decode actually reduced resolution, avoiding full re-decodes on every render or slice. PDF link parsing is bounded to visible plus tapped pages and coalesces concurrent taps to one parse; PDF page text is prefetched and read off-thread through a 4-page LRU. Explorer thumbnails use a bounded 256-file disk cache and single-pass RGB_565 JPEG decode instead of PNG's two-pass decode.
- **Explorer and indexes:** `ColorIndex` updates incrementally on listings, edits, moves, renames and deletes, so a colour query no longer walks the whole SAF tree. Folder listings and validated counts seed from disk with bounded tile prefetch. Sync queues are indexed once per change instead of scanned by every tile, and the editor reads only the sync state it displays.
- **LLM/VLM work:** Local RAG chunks notes by headings/paragraphs and stores deterministic normalised 64-dimensional hashed bag-of-words vectors in SQLite. Retrieval combines cosine similarity with exact token overlap and sends only top-K (1–10) relevant chunks instead of full-context stuffing. Static system instructions remain first for provider prompt caching (including Anthropic cache breakpoints), with configurable lazy metadata/`read_note` loading, selection/paragraph-only sends, one-time image OCR/visual-description extraction, history image stripping, image downscaling and low-detail tiles, one PDF for more than five pages, rolling summaries, trimmed formatting, and output/token limits. Notes in encrypted vaults are excluded from the on-disk index.
- **Scan and background work:** The scan ink vectorizer runs off the main thread with linear-time sliding-window box blur/Sauvola support, a kept-pixel flood and hard caps (150,000 traced samples; bail-out above 50% ink) to bound pathological images. Clipboard inspection reads only the clip description instead of querying the provider on every touch. PDF text/link warming, metadata rendering, settings persistence and sync bookkeeping are off the main thread and coalesced; inactive tabs are held under an LRU memory budget.

Design notes and isolated device measurements for the text path are in `docs/text-reflow-performance.md`; native-text benchmark methodology and limits are in `docs/native-text-benchmark.md`. Those figures isolate parts of the pipeline and are not claims of sustained frame rate.

---

## Security, privacy, and cryptography

Polars has no first-party backend and no Polars-operated telemetry. Its security-relevant flows are implemented locally and are opt-in except for the enabled-by-default update check and any network operation the user enables. The full policies, including bundled third-party SDK caveats, are in [SECURITY.md](SECURITY.md) and [PRIVACY.md](PRIVACY.md).

### Network destinations

| Function | Destination / mechanism | Scope |
|---|---|---|
| App update check/download | `api.github.com` Releases API and the release asset's HTTPS URL | Public repository release metadata and APK bytes only |
| Handwritten-math models | Pinned GitHub Releases in `NeDDy3z/Sponka-Math-Models` | Optional downloaded ONNX/tokenizer files for TexTeller 3.0 (default), pix2text-mfr 1.5, or PP-FormulaNet-L 1.0, size-checked and SHA-256-verified; no note strokes or notes sent |
| Speech-to-text model | Pinned Hugging Face revision of `Xenova/whisper-tiny` | Optional downloaded quantized ONNX encoder/decoder and vocab for Whisper Tiny (~42 MB), size-checked and SHA-256-verified; no audio, recordings, or transcript text sent. All dictation and transcription inference runs on-device |
| Custom handwritten-math LLM | User-configured OpenAI-compatible endpoint | Only when that option is selected and invoked; sends rendered handwriting PNG, prompt, model, and API key to the chosen provider |
| Google Drive sync | Google OAuth 2.0 and Drive API v3 over HTTPS | Optional; `drive.file` scope only |
| Nextcloud sync | Nextcloud WebDAV/OCS over HTTPS (optional user-approved HTTP) | Optional; app password stored in AndroidKeyStore-encrypted SecureBlob |
| WebDAV sync | User-supplied WebDAV folder URL over HTTPS (optional user-approved HTTP) | Optional; password stored in AndroidKeyStore-encrypted SecureBlob |
| Filen sync | Filen HTTP API over HTTPS | Optional; email/password/2FA sign-in, client-side encrypted uploads |
| Dropbox sync | Dropbox API v2 over HTTPS; OAuth PKCE | Optional; refresh token stored in AndroidKeyStore-encrypted SecureBlob |
| Local-network cast | On-device HTTP/MJPEG server on the device's LAN address (port 8000 or next free port) | Optional; only after you press Start in the Cast popover | Notes/page/screen frames are sent as unauthenticated plain HTTP to browsers on the same network that have the link |
| Python package manager | `pypi.org` JSON API and `files.pythonhosted.org` wheel downloads over HTTPS | Only when you refresh the catalogue or install/update a package from the allowlisted pure-Python catalogue | Package names/metadata requests and wheel bytes; no note content is sent. Wheels must be `py3-none-any`, match the PyPI SHA-256 digest and pass size/path/native-extension checks before staged installation |
| Python Notebook cells | Any public HTTPS host explicitly contacted by code in a cell (TCP port 443, verified TLS) | Only when a cell you run makes a network request (for example `urllib.request` or an optional `requests` download) | URLs, request data/headers, and responses/downloaded bytes chosen by that code; direct connections to loopback, private/LAN, link-local, CGNAT, multicast, reserved, IPv6-transition addresses, plain HTTP/other ports, UDP/raw sockets and listening sockets are blocked. Downloaded files enter the session sandbox and may be saved in the note snapshot under its limits; no Polars relay is involved |
| Handwriting OCR | ML Kit on-device models | Downloaded on first use; strokes are recognized locally |
| LLM/VLM features | User-selected Gemini, OpenAI-compatible, Anthropic, or custom endpoint | Only when the user invokes an LLM feature; sends the relevant prompt, note text, and rendered page/PDF attachments |
| LAN/companion sync | Direct TLS connection to a paired Linux companion | Opt-in; no cloud relay |

### Android Backup and secret handling

`backup_rules.xml` and `data_extraction_rules.xml` use an explicit allowlist. Android Auto Backup and device-to-device transfer may copy only `config/` (settings and local metadata, without LLM API keys), imported `fonts/`, `templates/`, `stamps/`, and `theme/`, and harmless panel-placement preferences (`zoombar.xml`, `pencilcase.xml`). Everything else is excluded by omission:

- `vaultwork/` — temporary plaintext/working files for unlocked encrypted folders
- `pgp/` — passphrase-wrapped OpenPGP secret keys
- `share/` and companion preferences — TLS identity/token, pairing pins, companion grants database, addresses, and nicknames
- `note_thumbs/`, `session/`, `session-b/`, `session_*`, `tab-sessions/`, `pdfsrc*`/`noteimg*`/`savetmp*`/`batchpdf*`/`port*`/`pdfexport`/`pdfcommit`/`recordings`, and cache `dictation/` — thumbnails, sessions, plaintext working/export files, in-progress recordings, and transient dictation PCM (deleted immediately after conversion)
- `llm_rag.db`, `note_links.db`, `note_keywords.db` — local plaintext retrieval/link/keyword search indexes (the link graph and keyword index are rebuildable caches: the graph self-heals from note files on open/Graph refresh, and keyword search rebuilds from per-folder metadata sidecars when needed)
- `addons/` and ML Kit-managed models — downloadable model files
- `python_notes/` — app-private Python engine config/cache, extracted package site-packages, and per-session sandbox working copies (the authoritative notebook sandbox snapshot travels in the note bundle, but these working copies are excluded from backup/device transfer)
- `latex_ai.xml`, `math_llm_secure.xml` (custom handwritten-math key, encrypted with AndroidKeyStore AES-256-GCM SecureBlob), `note_tabs_workspace.xml`, and the app-owned Internal storage notes folder (`getExternalFilesDir(null)/Notes`)
- `cacheDir/` (including update APKs) and `noBackupFilesDir/sync/` plus `noBackupFilesDir/sync-<provider>/` (sync tokens/credentials metadata, records, logs, covers) — excluded by Android's backup rules/no-backup storage
- `shared_prefs/nextcloud_secure.xml`, `webdav_secure.xml`, `dropbox_secure.xml`, and `filen_secure.xml` — service credentials encrypted with AndroidKeyStore AES-256-GCM (SecureBlob) and excluded from the backup allowlist

Drive sync account tokens, sync records, and logs live under `noBackupFilesDir/sync/`; the other cloud providers keep their encrypted credentials in AndroidKeyStore-backed `SecureBlob` preferences and their sync records/logs under `noBackupFilesDir/sync-<provider>/`, all excluded from backup. Companion state lives under `filesDir/share` and related prefs, excluded from backup. Profile LLM keys are stored in plain app-private SharedPreferences (`latex_ai.xml`, protected by Android's app sandbox), while the custom handwritten-math API key is additionally sealed with AndroidKeyStore AES-256-GCM (`math_llm_secure.xml`); both are excluded from Android backup/transfer and settings backups. Restoring a backup therefore requires re-entering keys, re-pairing companions, and re-downloading models.

### Encrypted folders (vault)

`app/src/main/java/com/xnotes/crypto/VaultCrypto.kt` seals a chosen folder:

- **Password KDF:** Argon2id, version 1.3, 16-byte random salt. Default parameters: 64 MiB memory, 3 iterations, 1 lane. UI/configurable bounds: 8,192–262,144 KiB memory, 1–16 iterations, 1–4 lanes. Header-supplied parameters are rejected outside those bounds.
- **Content cipher:** AES-256-GCM with 128-bit authentication tag and random 96-bit nonce per file; file authentication uses the `xnotes-vault-file-v1` AAD label. Header authentication uses version-specific AAD labels (`xnotes-vault-header-v1` and `xnotes-vault-header-v2`), so a modified header cannot downgrade a format-2 vault to plaintext-name handling.
- **Key hierarchy:** password-derived key-encryption key wraps a random 256-bit data key in the vault header. Only the data key is kept in `VaultSession` process memory while unlocked; locking zeroes it. Format-2 folder-name keys are derived per directory with HMAC-SHA256 from the data key and a stable 128-bit directory id; child directory ids are random and travel in encrypted folder names.
- **File envelope:** magic `XNE1`, nonce, ciphertext, GCM tag; header magic `XNV1` (format byte 1 or 2). A file without the envelope magic is passed through for import compatibility and sealed on next save. Authentication failures reject the file before plaintext is returned.
- **Format 2 obfuscation (new encrypted folders):** file names and folder names are encrypted, not just their bytes. This is Polars' own format (inspired by Cryptomator's published design, not byte-compatible with Cryptomator vaults). Logical names are sealed with deterministic AES-256-GCM-SIV (RFC 8452, Bouncy Castle) under a per-directory key, with output encoded as lower-case base32 (directory ids as lower-case hex) so case-insensitive SAF providers and sync services preserve it byte for byte. Physical files are `xf.<nonce>.<ciphertext>` and folders are `xd.<dirId>.<nonce>.<ciphertext>`; folder `dirId` is authenticated as AAD, so children keep their encrypted names when a folder is renamed or moved. A plain `.xnotes-vault` marker stays at the vault root so the folder can be recognised. Root folder name, tree shape, entry counts, sizes, timestamps, and deterministic equality of an unchanged name remain visible metadata; logical names and plaintext contents do not. The app presents a decrypted virtual view inside the vault: create, rename, move, copy, delete, templates, colour/metadata sidecars, imports and exports all map logical names to encrypted physical entries through the same key; copies across a vault boundary transcode in memory.
- **Synchronisation compatibility:** the `.xnotes-vault` marker and every opaque `xf.*`/`xd.*` entry inside a format-2 vault are ordinary files and folders on disk. Cloud sync (Google Drive, Nextcloud, Filen, Dropbox, and WebDAV, including their vault-sidecar blobs and three-way conflict copies) mirrors them as opaque entries without reading or changing their names or bytes; conflict suffixes are carried in an extra token that keeps the encrypted base name valid and is decoded back to the visible `(Device)`/numbered suffix. External folder-sync tools such as Syncthing, Dropbox, a NAS client, or the Drive app therefore copy only ciphertext with obscured names. Sync mirrors the marker and opaque ciphertext entries even while the vault is locked (no key is needed to copy ciphertext); the app's virtual view cannot list, open, create into or write through a locked vault, and deletions inside an encrypted vault remove the encrypted entry without writing plaintext names to Trash metadata. Legacy format-1 vaults (header byte 1) remain readable and syncable with their original plaintext names and encrypted contents; create a new encrypted folder to obtain name obfuscation.
- **Plaintext handling:** unlocked notes use a private `filesDir/vaultwork/` area that is overwritten with zeros and deleted on lock/close via `secureDelete`/`secureDeleteTree`. Vault notes are excluded from link indexing, recent lists, pins, trash metadata, and on-disk view state; removed entries are purged from indexes. Vault folders cannot be nested.

### OpenPGP export/import

`PgpKeyStore.kt` provides signed and encrypted note transfer:

- **Keys:** Ed25519 signing key plus Curve25519/X25519 encryption subkey; OpenPGP user ID and fingerprints are shown in the key manager.
- **Message protection:** AES-256 encryption with integrity-protected encrypted data (modification detection), SHA-512 signatures over the literal data, and literal file name preservation. Export signs with the chosen private key and encrypts to the chosen recipient; import requires a trusted/imported verification key and verifies both integrity and signature before returning plaintext.
- **Secret key storage:** armored in `filesDir/pgp/`, wrapped with the key passphrase using AES-256 and an iterated S2K count (`0x96`), excluded from Android backup/transfer. Exported private keys remain passphrase-wrapped. The UI requires at least eight characters when generating a key; imported keys may have no passphrase. Failed/tampered messages return generic damaged/mismatch errors; decrypted buffers are zeroed after import/use.

### Google Drive authentication and sync security

- **OAuth 2.0 Authorization Code flow** in the system browser, using **PKCE S256** (48 random bytes for the verifier, SHA-256 challenge), a random 24-byte `state`, and a one-time loopback listener on `127.0.0.1` with an ephemeral port.
- **Scope:** `https://www.googleapis.com/auth/drive.file`. Polars can only see/modify files it creates or opens through this scope, under its `Polars` Drive folder (existing `xnotes` folders are adopted and renamed once so sync records keep their ids).
- **Consent-screen branding is server-side:** Google's confirmation page shows the OAuth app name configured in Google Cloud Console (Google Auth Platform → Branding → App name), not a string from the APK. Keep that app name and any public logo set to `Polars`; supply any separate Polars OAuth client through the untracked `drive-credentials.properties` (`drive.client.id` / `drive.client.secret`), never in committed source.
- **Tokens:** access and refresh tokens live in private no-backup storage. Disconnect revokes the refresh token and clears local sync records; Drive content is not deleted by disconnect. No Google SDK is embedded; requests use the platform HTTPS stack.
- **No application-level end-to-end encryption for ordinary Drive files:** note files outside an encrypted folder are uploaded as-is. Inside a format-2 vault the file and folder names are obscured and every note, sidecar and asset is AES-GCM ciphertext on disk before upload, together with the vault marker; legacy format-1 vault files are AES-GCM ciphertext but keep their old plaintext names. Other files rely on Google Drive account/transport security. Use a format-2 vault or PGP export for client-side confidentiality.

### Other cloud sync authentication and security

Polars can sync the explorer folder with **Nextcloud**, **Filen**, **Dropbox**, or any **WebDAV** server instead of Google Drive. The provider is chosen in **Sync** or **Preferences → Cloud service**; each provider is signed in separately, and switching keeps the other providers' credentials and records on disk until explicitly disconnected. All providers use the same shared planner, `.xnote/syncignore` rules, explorer indicators, conflict prompts, queue/retry display, and Sync dashboard; Polars operates no relay.

- **Nextcloud:** signs in with the server URL, user name, and an app password (created under Nextcloud → Settings → Security → Devices & sessions). The client calls Nextcloud WebDAV with HTTP Basic auth over HTTPS, reads the account user id through OCS, and stores the app password encrypted in `SecureBlob` (AES-256-GCM via an AndroidKeyStore key). **Accept https only** is on by default; plain `http://` requires explicit confirmation and a warning, because HTTP exposes the app password and notes to the network.
- **WebDAV:** uses a user-supplied full folder URL as the sync root, with user name and password. It reuses the same WebDAV client, HTTPS-only default, explicit HTTP warning, and AndroidKeyStore-encrypted `SecureBlob` storage. The WebDAV server operator controls the storage and its policies.
- **Filen:** signs in with email, password, and optional two-factor code. Login derives credentials locally (PBKDF2-SHA512 for legacy auth v2; Argon2id for auth v3 using Bouncy Castle) and stores the API key, master keys, and session in AndroidKeyStore-encrypted `SecureBlob`. File names, metadata, and chunks are encrypted locally with Filen's current AES-256-GCM scheme before upload; the Filen server sees encrypted payloads and account metadata, not plaintext notes outside any Polars encrypted folder.
- **Dropbox:** uses OAuth 2.0 PKCE (S256) in the browser with Dropbox's public app key; the user pastes the short-lived code back, which is exchanged for a refresh token and account email kept in AndroidKeyStore-encrypted `SecureBlob`. No Dropbox SDK is embedded; API calls go directly to Dropbox over HTTPS.
- **No application-level end-to-end encryption for ordinary files on Nextcloud, WebDAV, or Dropbox:** notes outside a format-2 encrypted folder are uploaded as-is and rely on the provider's account/transport security. Filen supplies its own client-side encryption, but Polars encrypted folders (format 2) remain the cross-provider way to keep both names and contents opaque. All providers transfer vault markers and `xf.*`/`xd.*` ciphertext entries unchanged.
- **Credentials and sync state:** credentials live in private `SecureBlob` SharedPreferences (or Drive's no-backup token store), are excluded from Android backup/device transfer and settings backups, and are never logged. Sync records/logs live under `noBackupFilesDir/sync/` (Drive) or `noBackupFilesDir/sync-<provider>/` (others); disconnecting clears local credentials and records for that provider only and leaves remote files unchanged.
- **Provider differences:** Google Drive provides incremental change tokens, cover thumbnails, and revision history; the other providers relist folders, compare bytes/content hashes, and identify versions by Nextcloud ETag, Dropbox `rev`, or Filen UUID. They do not upload cover thumbnails or keep remote revision history, so conflict prompts use the current remote copy; encrypted and ordinary files still follow the same three-way planner, conflict prompts, and trash/ignore policies.

### Python execution, packages, and model-invoked tools

- **Local Python runtime:** Chaquopy embeds CPython 3.10 and the bundled scientific wheels inside the app process under Android's app sandbox (`arm64-v8a`). The notebook engine is dormant until the user presses Start engine or an approved VLM Python tool runs. Execution is serialized through `ComputeManager`, bound to a per-note or per-instance logical session (namespace, execution counter, working directory), and cancellable with `KeyboardInterrupt`; sandbox files live under `filesDir/python_notes/<session-hash>/sandbox` and are mirrored into the note bundle under strict limits.
- **Path sandbox, not an OS jail:** `xnotes_kernel.py` wraps common Python file APIs (`open`, `os`, `os.path`, `pathlib`, shutil-relevant calls) so user cells can read/write inside their session sandbox and read-only system/package paths, while absolute writes by user frames outside the sandbox and parent traversal raise `PermissionError`; trusted scientific-library frames and Chaquopy's asset importer receive narrow internal exceptions. Because code still runs in-process with the app's UID and Python/Java interop, treat notebook code and model-proposed Python as trusted local code, not a security boundary against a malicious author.
- **Process guard:** `import subprocess` is allowed for compatibility, but process creation is denied with `PermissionError`: `subprocess.Popen`/`run`/`call`/`check_call`/`check_output`/`getoutput`/`getstatusoutput`, `os`/`posix` `system`/`popen`/`fork`/`exec*`/`spawn*`/`posix_spawn*`, `_posixsubprocess.fork_exec`, `multiprocessing`, `pty`, and process audit events are blocked (and `ctypes`/`cffi`/Java interop remain blocked).
- **Cell network guard:** a Python audit hook plus socket wrappers restrict outbound connections to verified TLS on TCP port 443 to public-unicast IPv4/IPv6 addresses. Hostnames are resolved by `socket.create_connection`/`urllib`/optional HTTP clients and each resolved address is validated; direct hostname connects, loopback/private/LAN/CGNAT/link-local/multicast/reserved/site-local/IPv6-transition/scoped addresses, plain HTTP and non-443 ports, UDP/raw/datagram sockets, `bind`/`listen`/`accept`, `sendto`/`sendmsg` and external `AF_UNIX` connects/binds are rejected with `PermissionError`. `AF_UNIX` socketpairs remain available for in-process asyncio plumbing; TLS verification uses Chaquopy's bundled CA bundle (`SSL_CERT_FILE`/`REQUESTS_CA_BUNDLE`), and `SSLContext.wrap_socket`/`wrap_bio` reject client contexts with `verify_mode != CERT_REQUIRED` or `check_hostname=False`. Downloads write only through the sandbox file guard. This is a network guardrail, not an OS firewall; code still runs in-process and can send any data it can already access to a public HTTPS host it chooses, so only run trusted notebooks/model code.
- **Package manager:** only an allowlisted catalogue of pure-Python packages on `pypi.org` is eligible. Wheels must be `py3-none-any`, come only from `pypi.org`/`files.pythonhosted.org` over HTTPS, match the SHA-256 digest from PyPI JSON metadata, and pass archive path-traversal, symlink, native-extension/ELF, per-entry/file-count/total-size and transaction checks before staged atomic installation into `filesDir/python_notes/packages/site-packages`. Dependencies must also be in the trusted catalogue; bundled NumPy/SciPy/SymPy/Matplotlib/Pillow/Polars/Manim/Manim Physics/Qiskit/Qiskit Aer are read-only and cannot be replaced. Disconnecting/removing installed packages does not touch note sandboxes.
- **VLM tool gate:** every model tool call passes `VlmPolicyBroker` before execution. Default is Ask; Allow runs without confirmation and Deny returns an explicit refusal without running. Ask blocks the model's tool thread until the user explicitly answers the app-wide approval dialog, which renders the tool/pane/title/description, bounded arguments, and Python code separately in a syntax-colored code block; pending prompts queue and stay visible even when the chat pane is hidden, and tapping outside or pressing Back does not dismiss or deny them. Tool arguments and Python code are untrusted model output: the UI escapes/renders them read-only, Python executes only after approval (or when policy is Allow), and results are returned to the user's configured provider as part of the tool loop. Users who need strict control should keep Python and note-writing tools on Ask or Deny.

### LAN / desktop companion transport

`ShareCrypto`, `ShareServer`, `Pairing`, `PairingClient`, `CompanionClient`, `CompanionService`, and `HostEngine` provide the TLS-only LAN stack:

- **Identity:** each side generates RSA-2048 self-signed X.509 certificate material (SHA-256 with RSA signature, ~10-year validity, localhost SANs) in a PKCS12 in-memory keystore. Fingerprints are SHA-256 of the DER certificate, shown as colon-separated uppercase hex.
- **Protocol floor:** TLS only, with TLS 1.3 and TLS 1.2 enabled when supported by the platform; no plaintext socket exists.
- **Companion pairing and trust:** trust-on-first-use plus a random 6-digit short authentication string. The Android side requires mutual TLS (client certificate presented and pinned server fingerprint checked). Pairing pins the companion certificate fingerprint persistently in `companion_pins.json` and the Room device store; rewiring or replacing a certificate requires forgetting and re-pairing. Unknown/stale pinned peers are refused rather than silently re-paired.
- **Framing and liveness:** JSON frames over mutual TLS with per-connection sequence numbers, 20-second heartbeats, 60-second silence timeout, and exponential backoff (2/5/15/30 s) on reconnects.
- **Authorization:** a paired companion sees only files explicitly granted to it. Folder grants cover their subtree; unshared paths are omitted from the shared index and ops against them are rejected. Create/delete requests require user approval notifications.
- **Commit model:** host-authoritative per-file versions are persisted with atomic temp+rename writes, with bounded op journals and base-version checks for replayed/resync operations; stale submissions receive `resync`. Shared files are stripped of local-only colour-inversion storage before transfer.
- **Legacy HTTP snapshot server core:** the `ShareServer` API also contains a TLS-only `/api/*` HTTP surface (bearer-auth, ETag/range handling, per-file leases, base-version conflicts, 128 MiB PUT limit, mDNS `_xnoteshare._tcp` advertisement, and 2-second delays after more than five auth failures in 60 seconds). The bearer token is 256 bits of `SecureRandom` data compared in constant time; pairing material in `filesDir/share/pairing.json` is private app storage. The current UI exposes the Companion live-sync path; the standalone `ShareService` HTTP server is dormant/unwired. `docs/share-sync.md` documents the snapshot/API protocol.

### Integrity and update boundaries

- Task data lives in the app-private Room database `databases/tasks.db` with fields for tasks linked to notes inside encrypted folders encrypted with an AndroidKeyStore AES-256-GCM key; tasks of locked encrypted folders are hidden from global indexes and their queued metadata mutations are encrypted until unlock drains them. Task backups are JSON or password-encrypted (`POLARS-TASKS-ENC-v1`, PBKDF2-HMAC-SHA256 120k iterations + AES-256-GCM) and restore by conflict-safe newest-first merge. Optional Google Calendar sync stores OAuth refresh/access tokens in AndroidKeyStore-backed `SecureBlob` (`calendar_secure`), requests only the `calendar.events` scope, uses `syncToken` incremental pulls, and resolves conflicts strictly as Google wins; background alarms and WorkManager periodic sync run only while **Background Sync & Alarms** is enabled.
- Handwritten-math model files (TexTeller 3.0, pix2text-mfr 1.5, PP-FormulaNet-L 1.0) are fetched from pinned `Sponka-Math-Models` GitHub Releases with HTTP Range resume and verified against pinned sizes + SHA-256 digests before installation. The optional Whisper Tiny speech model is fetched from a pinned `Xenova/whisper-tiny` Hugging Face revision with the same exact size + SHA-256 checks and stored under `filesDir/addons/speech/`; all dictation and transcript inference runs locally and temporary dictation PCM is deleted immediately after conversion. Custom math LLM keys stay in AndroidKeyStore-backed `SecureBlob`, and plain `http://` endpoints outside the local network show an unencrypted-traffic warning.
- Downloaded update APKs are size-capped (300 MiB), restricted to redirect chains during download, and checked for the expected package name before launch. Android's package installer enforces APK signature/update compatibility; Polars does not replace the system installer or add an independent release-signing pin.
- PDF and native document inputs are parsed defensively; invalid ZIP/PDF inputs fail without overwriting existing notes.
- The LAN companion is a direct device-to-device connection; there is no relay, so no note bytes transit a Polars-operated server.

### Privacy-relevant permissions

The manifest requests `INTERNET`; microphone access only while recording audio or actively dictating (temporary dictation audio is deleted immediately after local conversion); foreground-service permissions for recording, PDF export, cloud sync, and the LAN companion; network/multicast state and a wake lock for local-network service; notifications; `RECEIVE_BOOT_COMPLETED` and `SCHEDULE_EXACT_ALARM` for opt-in task due reminders; and `REQUEST_INSTALL_PACKAGES` for installing downloaded updates. Bundled OCR/ML, speech-to-text, and PDF engines run locally; cloud LLM calls occur only for features the user explicitly invokes.

---

## File synchronization

Polars has two independent synchronization paths plus manual file exchange: cloud folder sync (Google Drive, Nextcloud, Filen, Dropbox, or WebDAV) and LAN companion sync.

### 1. Google Drive sync (optional)

- Stores notes directly in your personal Google Drive using the `drive.file` scope and does not transmit your data to any third-party servers. Polars has no sync relay; Google Drive is the only destination for Drive sync traffic. Other providers are selected separately in section 1.1.
- Mirrors the explorer's current folder under a `Polars` folder in the user's Google Drive (legacy `xnotes` folders are renamed to `Polars` in place).
- Uses a Git-style three-way planner (`Syncer`/`Planner`) against per-path records of the last agreed state (`SyncStore`), with a content hash/size/mtime view of each side.
- Notes upload when closed, periodically while edited, or when Sync is requested; cloud-only notes appear dimmed and download on open or automatically per device preference. A format-2 vault found on Drive downloads its marker and opaque ciphertext tree as a whole so another device can unlock and browse it.
- Conflicting edits on two devices are never silently overwritten: the user is asked to keep mine, theirs, or both (the other copy is named after its device and kept separately). Delete-vs-edit and first-join clashes also prompt.
- Sync intervals: 1, 3, 5, 15, 30 minutes, or manual-only; optional Wi-Fi-only mode; push-only/pull-only actions; activity log and queue/retry display.
- `.xnote/syncignore` uses Gitignore-style lines (`/` anchors, `*`, `**`, `?`, character classes, `!` negation, trailing `/` for folders); **Don't sync** writes/removes lines for selected notes or folders. Ignored items remain local-only. Templates and Trash are handled according to sync path rules; sidecar helper files (`colors.json`, `color-names.json`, `pins.json`, `metadata.json`) merge entry by entry, and note-template/template files resolve by newer copy. Inside a format-2 encrypted folder, the vault marker and all `xf.*`/`xd.*` ciphertext entries sync as opaque files/folders; conflicts are resolved using opaque copies whose suffix tokens decode to the visible device/number suffix, and sync deletions remove encrypted vault entries directly instead of writing their names to plaintext Trash metadata.
- Sync state is kept in no-backup storage; changing the granted folder or finding an unreadable/empty tree pauses rather than deleting remote data. Syncthing is detected and warned against using on the same folder.

### 1.1 Other cloud providers: Nextcloud, Filen, Dropbox, and WebDAV (optional)

Choose the preferred provider from the Sync screen service chooser, or under **Preferences → Cloud service**. Each provider signs in separately and keeps its own credentials and sync records; the Sync page shows the same dashboard (Changes, Needs you, Synced, Cloud-only, Not synced, Recent, Settings), push/pull/sync/fetch controls, interval/Wi-Fi/download settings, ignore-file policies, explorer indicators, conflict prompts, and log for every provider.

| Provider | Setup | Remote sync folder | Credentials and transport |
|---|---|---|---|
| Nextcloud | Server URL, user name, app password | `Polars` under the account root | WebDAV/OCS over HTTPS (HTTP only after explicit warning); app password in AndroidKeyStore-encrypted SecureBlob |
| Filen | Email, password, optional 2FA | `Polars` under the account base folder | Filen API over HTTPS; end-to-end AES-256-GCM file encryption; session in SecureBlob |
| Dropbox | Open Dropbox OAuth page, paste code | `Polars` at the account root | Dropbox API v2 over HTTPS with OAuth PKCE; refresh token in SecureBlob |
| WebDAV | Full folder URL, user name, password | The supplied folder URL is the sync root | WebDAV over HTTPS (HTTP only after explicit warning); password in SecureBlob |

All four share the Drive implementation's three-way planner, `.xnote/syncignore` Don't sync rules, conflict/delete prompts, download-on-open/automatic behavior, manual/interval checks, Wi-Fi-only mode, queue/retry dashboard, and format-2 vault opaque-ciphertext handling. Providers without Drive change feeds relist on a pass and use ETag/Dropbox `rev`/Filen UUID plus content hashes/byte comparison instead of Drive's change token; they currently upload no cover thumbnails and keep no remote revision history, so conflict comparison uses the live remote copy. Per-provider records and logs live under `noBackupFilesDir/sync-<provider>/` (Drive keeps its existing `noBackupFilesDir/sync/`). Disconnecting a provider clears only that provider's local credentials and records; remote files remain until deleted in that service.

### 2. Linux desktop companion (mutual-TLS live sync)

- Enabled from the **Companion** screen. The Android app dials a paired Linux companion over the local network; for USB use `adb reverse tcp:42317 tcp:42317` and `127.0.0.1`.
- After the 6-digit pairing ceremony, the companion is permanently pinned by certificate fingerprint. Multiple companions can be remembered, with one active at a time; each can be renamed, edited, switched, or forgotten. Forgetting removes the TLS pin, address, and all grants.
- **Shared files policy:** per-companion grants are managed in the Policy screen. Folder grants include the subtree; tri-state UI shows partial folder grants. Unshared files are not listed or served.
- **Live document sync:** the host-authoritative engine exchanges framed operations for committed and live strokes, page styles, text boxes, tables, images, audio, markups, page add/remove, room edits, viewport state, file creation, file links, and deletions. Live stroke samples stream during drawing while committed versions and op journals provide catch-up after disconnects. Encrypted-folder entries are not decrypted for companion editing; shared vault files remain opaque ciphertext and the `.xnotes-vault` marker is included in the share index.
- **Conflict and safety controls:** stale base versions trigger `resync`; create/delete requests require approval; reconnection uses exponential backoff; a 60-second silence timeout tears down dead links. The engine strips local-only inversion flags before serving bytes and uses temp-validated note replacement.

### 3. Manual exchange

- Settings backup zip for preferences/fonts/templates/stickers/code theme.
- PDF export for notes, reader files, and pages.
- `.sdocx` export/import for Samsung Notes exchange, including typed-note flow rich text and per-character text-box styles.
- OpenPGP `.pgp` export/import for signed, encrypted note transfer.
- Direct file sharing/export of `.pnote`, `.pcanva`, images, audio, and pages through Android shares.

---

## Repository layout

| Path | Contents |
|---|---|
| `app/src/main/java/com/xnotes/canvas/` | Canvas/input/render state, live ink, selection, insert-space math |
| `app/src/main/java/com/xnotes/core/` | Document models, stroke/shape math, PDF/text/chat/sync/tab engines, vault physical-name format (`core/vault/VaultNames.kt`) |
| `app/src/main/java/com/xnotes/crypto/` | Vault content/name encryption and OpenPGP key/message handling |
| `app/src/main/java/com/xnotes/share/` | TLS identity, ShareServer API, companion protocol, Room grants/devices |
| `app/src/main/java/com/xnotes/python/` | On-demand Python runtime bridge, per-note kernel scheduler/sessions, sandbox store, notebook persistence model, foreground compute service and Compute Manager UI |
| `app/src/main/python/` | Bundled Python kernel (`xnotes_kernel.py`), pure-Python Polars compatibility layer (`polars.py`), pure-Python Manim/Manim Physics layers (`manim.py`, `manim_physics.py`), and bundled Qiskit/Qiskit Aer compatibility packages (`qiskit/`, `qiskit_aer/`) |
| `app/src/main/java/com/xnotes/platform/` | Android integrations, OCR/LLM clients, PDFium/tree-sitter bridges, update manager, sync services |
| `app/src/main/java/com/xnotes/ui/` | Compose UI, editor, explorer, Math Studio, LLM chat, settings, license browser |
| `app/src/main/assets/wiki/` | Localized in-app Markdown technical wiki (`en`, `pt-BR`, `zh-Hans` with English fallback) rendered read-only by `WikiPane` |
| `app/src/main/assets/templates/` | Bundled note/canvas templates and the AI template guide |
| `app/src/main/cpp/` | Vendored PDFium, tree-sitter, grammars, JNI bridges and CMake files |
| `app/src/test/java/` | Host JVM unit tests (crypto, sync, math, LLM helpers, UI logic) |
| `app/src/androidTest/java/` | On-device instrumentation tests |
| `REUSE.toml`, `LICENSES/` | REUSE licensing metadata and canonical license texts |
| `docs/` | Protocol, share/sync, text-reflow, and native text benchmark notes |

## Testing

Host unit tests cover the pure-JVM portions of the app, including vault content/name cryptography (format-2 deterministic AES-GCM-SIV names, directory binding, tamper rejection, header-downgrade rejection and legacy v1 compatibility), OpenPGP key handling, sync planning/merge/ignore behavior including opaque vault entries and suffix-safe conflict names, ShareCrypto/pairing/protocol, Math Studio expressions/matrices/data/fields/snapshots, instance creation/targeting/placement, OCR/table/PDF manifest logic, Python notebook persistence and package-manager validation, LLM prompt/RAG/profile/tool-policy helpers, provider URL/request-body/default-model migration and response parsing, and update version/release parsing.

```bash
./gradlew :app:testDebugUnitTest --console=plain
# Cached offline verification
./gradlew :app:testDebugUnitTest :app:assembleRelease --offline --console=plain
```

The Chaquopy runtime/tool plugin and wheel downloads are cached by Gradle/pip after the first online build. Python source lives in `app/src/main/python/`: `xnotes_kernel.py` (per-session namespaces, path, process and network sandbox guards, rich-output protocol and cancellation), `polars.py` (the bundled Polars-compatible DataFrame layer), `manim.py` (the bundled Manim-compatible animation layer) and `manim_physics.py` (the bundled pure-Python Manim Physics-compatible layer). The optional pure-Python package manager fetches an allowlist of wheels from PyPI at runtime; the bundled scientific stack remains read-only and available offline.

Device tests target the shared split toolbar UI. Run with a connected Android device/emulator via the normal Gradle connected-test task.

## Licensing and source references

- Project-authored code is licensed under the MIT License unless a file says otherwise.
- The repository follows the **REUSE** specification: every file has copyright and SPDX metadata via file headers or `REUSE.toml`; canonical license texts are in `LICENSES/`.
- Bundled third-party components include xnotes, Sponka-derived UX/code, PDFium and its dependencies, tree-sitter and grammars, Bouncy Castle, ML Kit, Onyx SDK, PDFBox, fonts, and data libraries. The encrypted-folder design is inspired by [Cryptomator](https://github.com/cryptomator/cryptomator) (GPL-3.0-only), without bundling its source or binaries; Cryptomator is thanked in `CONTRIBUTING.md` and credited in the in-app license browser. The in-app **Open Source Licenses** browser (About → Open Source Licenses) lists the bundled components, community credits, notices, and full license texts grouped by app, community, libraries, fonts, native libraries, data/queries, and platform notices.
- Source repository: `https://github.com/ResendeGHF/polars-notes` (About footer links there).
- Contribution, commit, testing, and REUSE rules are in `CONTRIBUTING.md`.

## Known limits

- Native builds target `arm64-v8a` only.
- Cloud sync (Google Drive, Nextcloud, Filen, Dropbox, and WebDAV) is file-level, not CRDT/line-level merge; binary notes and concurrent edits are reconciled by version/conflict prompts rather than automatic content merging. Sidecar metadata/colour/pin files have entry-level merge. Encrypted format-2 vault entries sync as opaque ciphertext blobs with obscured names; conflict copies use suffix-safe opaque names and deletions inside a vault may delete the encrypted local entry without plaintext Trash metadata. Legacy format-1 vaults remain readable but keep their original plaintext file and folder names.
- Google Drive keeps change feeds, covers, and revision history; Nextcloud, Filen, Dropbox, and WebDAV use folder relisting and service-native versions, upload no cover thumbnails, and resolve conflicts against the current remote copy. Plain HTTP for self-hosted Nextcloud/WebDAV is allowed only after explicit confirmation and exposes traffic to the network.
- **Cast is unauthenticated plain HTTP on the local network:** while active, any device on the same network that can reach the shown address can view the cast page or screen. Stop Cast when finished, avoid untrusted shared networks, and use an encrypted folder or avoid casting sensitive pages if that is not acceptable.
- The HTTP snapshot server (`ShareService`) is not currently wired to a user-facing switch; the active LAN sync path is the Companion client. Canvas HTTP-PDF export limits described in `docs/share-sync.md` apply to that dormant API.
- Handwritten-math recognition defaults to the optional TexTeller 3.0 model download; pix2text-mfr 1.5 and PP-FormulaNet-L 1.0 can be downloaded instead, or a custom OpenAI-compatible LLM API can be configured. Without an installed/configured choice, basic structural recognition is used. The custom LLM option sends the handwriting image, prompt, and API key to that endpoint; plain HTTP outside the local network is unencrypted.
- LLM features require user-supplied provider credentials/endpoint and send only the requested prompts/attachments/tool results to that provider. Model-invoked Math Studio work is gated per tool by Allow/Ask/Deny policies; model-proposed Python runs locally through the notebook runtime and should be reviewed in the Ask dialog before approval.
- Python Notebook code runs in-process with the app's Android sandbox plus Python-level path, process and network guards, not a separate OS sandbox or firewall; cells can download from public HTTPS hosts or send code-accessible data there when run, so only run trusted notebooks/model code. The allowlisted package manager fetches pure-Python wheels from PyPI at runtime and verifies digests, archive paths and constraints before transactional installation.
- Update checking requires HTTPS access to GitHub and relies on Android's package installer for APK signature enforcement.
