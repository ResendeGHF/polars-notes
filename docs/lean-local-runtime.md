# On-device Lean 4 runtime

The Lean 4 studio supports two backend tiers:

1. **On-device built-in (default)** — the default is **Use built-in runtime**: the bundled
   `arm64-v8a` Lean 4 compiler (`liblean.so`, `lean --server`) with Core Lean 4 + Std `.olean`
   files, run completely offline with direct stdio LSP and no Termux, server URL or WebSocket.
   The same card also offers **Use on-device :8080** for the legacy Termux/proot or another
   on-device loopback server at `ws://127.0.0.1:8080/websocket/mathlib`.
2. **Companion PC / cloud** — `wss://…/websocket/<project>` (lean4web/self-hosted) or a loopback
   port-forward (`ws://127.0.0.1:3000`). Optional, for Mathlib and heavy projects.

There is no separate Offline-only backend option. New projects default to On-device built-in, and
legacy projects that stored blank or `offline` backend modes migrate to the built-in runtime.

## Where the artifacts come from

The compiler, cross-build scripts, packaging manifest and GitHub Actions workflow live in the
sibling repository `polars-lean4-android`, imported into Polars Notes as a git submodule at
`polars-lean4-android/`:

- `polars-lean4-android/scripts/build-release.sh` builds Lean **v4.37.1** for
  `aarch64-linux-android` with the Android NDK and packages:
  - `dist/arm64-v8a/liblean.so` (the `lean` executable),
  - `dist/arm64-v8a/libleanshared.so` (plus required sibling `.so` files such as `libgmp.so`,
    `libuv.so` and `libc++_shared.so`),
  - `dist/assets/lean/olean.zip` (Core Lean 4 + Std `.olean`/`.ilean` files),
  - `dist/assets/lean/UTC` (minimal TZif file for Lean's LSP watchdog timezone lookup),
  - `dist/manifest.json` (version, ABI, sizes and SHA-256 checksums).
- Lean is built with GMP 6.3.0 (`USE_GMP=ON`) so its `.olean` bignum encoding matches the host
  stage0 toolchain; a mismatched build fails at runtime with “incompatible header”.
- `app/build.gradle.kts` adds `polars-lean4-android/dist/arm64-v8a` as a `jniLibs` directory and
  `polars-lean4-android/dist/assets` as an assets directory when the distribution exists.
  `useLegacyPackaging = true` ensures Android extracts `liblean.so` into `nativeLibraryDir`, where
  it is executable.
- Alternatively run `./scripts/build-release.sh --install-to ../app` to copy the artifacts into
  `app/src/main/jniLibs/arm64-v8a/` and `app/src/main/assets/lean/`.

The manifest requires `android:allowNativeHeapPointerTagging="false"` in the host app manifest
because Lean stores boxed values in the top byte of heap pointers.

To update the pinned Lean version, change it in `polars-lean4-android/scripts/build-release.sh`,
`package-release.sh`, `build-stage1.sh` and `README.md`, then run the release workflow.

## Runtime flow

- `LeanLocalRuntime.start(context, extraLeanPath)` runs off the main thread, locates
  `nativeLibraryDir/liblean.so`, extracts `assets/lean/olean.zip` and the UTC timezone asset once
  into `filesDir/lean/` using the bounded ZIP reader, and starts `liblean.so --server` with
  `LEAN_PATH`, `LEAN_HOME`, `HOME`, `TMPDIR`, `TZ` and `LD_LIBRARY_PATH` set. When Mathlib
  modules are in use, `extraLeanPath` points at the lazily materialized Mathlib library root.
- `LeanLspClient.local(session, onState)` speaks LSP JSON-RPC with Content-Length framing
  directly over the process's stdin/stdout. There is no listener socket or WebSocket for the
  built-in backend.
- The existing Infoview shows goals and diagnostics. A proof is marked **Verified** only after the
  server publishes diagnostics for the current document version with no errors, no `sorry`/`admit`,
  no custom `axiom` declarations, and at least one theorem/lemma/example/def/abbrev.
- Minimizing or closing the floating studio sends LSP shutdown and destroys the process. The
  `:lean` worker process exits after a short idle grace period so an unused studio does not keep
  its native libraries resident.

## Process isolation

- **Lean** runs in `android:process=":lean"` (`LeanWorkerService`). The service owns
  `liblean.so --server`, the LSP client and the process pipes; the UI sends document operations
  over Binder and receives `LeanLspState` snapshots. If Android's LMK kills the worker, the note
  source and UI remain alive, the studio shows the worker-stopped message, and reopening/retrying
  starts a fresh worker.
- **Python** runs in `android:process=":python"` (`PythonWorkerService`). The UI process keeps the
  scheduler, notebook document and foreground-service notification; the worker owns Chaquopy and
  all native scientific packages. A worker crash/LMK kill marks affected sessions as error without
  discarding notebook cells or completed outputs.
- `XnotesApp.onCreate` only initializes UI-process components in the main process. Worker processes
  skip task indexes, ONNX Runtime and editor singletons to keep their memory footprint small.
- `PythonWorkerService` shuts down and kills its process when the engine is stopped; the Lean
  worker applies the same rule after its session has been idle for a few seconds.

## Optional Mathlib pack

Mathlib is never bundled in the APK. The **Lean 4 backend** dialog has a *Mathlib (optional)*
section that downloads the full Mathlib v4.37.1 pack once.

- Artifacts are built and hosted by the submodule repository
  `ResendeGHF/polars-lean4-android` as GitHub Release assets. `scripts/build-mathlib-pack.sh`
  clones the pinned Mathlib tag, runs the official `lake exe cache get`, adds the matching Lean/Lake
  modules, and writes 128 MiB `.pack` chunks plus `manifest.json` and `meta.json`. The
  `mathlib-pack.yml` workflow runs on `mathlib-v*` tags and uploads those assets to a release.
- The pack reuses Mathlib's leangz-compressed `.ltar` files (the Mathlib cache is ~460 MiB; with
  the Lean/Lake modules the current pack is ~658 MiB in 6 chunks). Download is resumable per chunk
  and SHA-256 verified against the manifest bundled in the APK. A configurable base URL exists for
  mirrors/testing (`MathlibPack.setBaseUrlOverride`).
- `MathlibPack.materialize` uses the bundled arm64 `libleantar.so` to unpack **only the transitive
  imports of the current file** into `filesDir/lean/mathlib/<pack-id>/lib/lean`. The import graph
  comes from `manifest.json`; no dependency parser runs in the app. `.olean`, `.olean.private`,
  `.olean.server`, `.ilean`, `.ir` and `.ir.sig` are kept because Lean 4.37 needs the IR parts to
  run imported initializers; `.trace`, `.hash` and `.c` are discarded. The compressed chunks stay
  on disk for later imports.
- Full Mathlib materialized is about 7.9 GB of library files; targeted imports are still
  substantial (for example `Mathlib.Tactic.Ring` is roughly 1.7 GB including its Lean/Lake
  dependency closure and IR initializer parts). Unused
  modules are never unpacked. Removing the pack deletes the chunks and all extracted files.
- `LEAN_PATH` includes the Mathlib root only when the current file imports from the pack. The
  proof-checking path still uses Lean's normal import-driven loading; no custom eager loader or
  module index runs at app startup.
- A second optional asset, `mathlib-v4.37.1-pack1-sources.zip` (~111 MB, stored uncompressed for
  reproducible hashes), contains the `.lean` sources for the exact packed modules. It is
  downloaded from the **Mathlib sources (optional)** section of the backend dialog and extracted
  under the pack's `sources/root`. The Lean worker adds that root to `LEAN_SRC_PATH`, which is the
  search path Lean's server uses for go-to-definition. A **Definition** chip in the studio asks
  Lean at the cursor and shows the target file, line and source excerpt. Init/Std sources are not
  bundled, so definitions from the bundled core can still report no source.

## Import and memory guardrails

- `LeanImports.scan` is a comment/string-aware header scanner (O(source length)). It detects exact
  `import Mathlib`, broad hubs such as `Mathlib.*.All` and transitive closures from the pack
  manifest.
- Before a local LSP session starts, missing Mathlib prompts to **Download / Use Companion / Stop**.
  Heavy imports show module count, unpacked size and device tier; **Proceed anyway** is required
  and applies only to the current import set/editor session (never persisted). **Stop** leaves the
  project unchecked; quick-fix chips replace broad imports with targeted modules.
- Device tier comes from `ActivityManager` total memory / `isLowRamDevice`. Thresholds are 200 MiB
  (Compact), 500 MiB (Standard) and 1 GiB (High-memory); exact `import Mathlib` and broad hubs
  always warn.
- On Compact devices, or when available memory is already low, Lean and Python are not kept
  resident together. Starting one shows a warning; the other is saved and stopped first. Notebook
  source/completed outputs and Lean project files are preserved, while in-memory Python variables
  are cleared and restoring them is done by re-running cells. Background calculations never evict
  an interactive engine.
- While a Lean session runs, the `:lean` service polls PSS/anonymous memory for the watchdog and
  worker process tree every 1.5 s. Crossing the soft threshold (28% of total RAM, capped by 80% of
  free memory at start) shows a non-blocking memory banner with **Stop checking**, which clears
  Verified/unchecked state without losing source. The hard kill threshold is 45% of total RAM
  (768 MB–4 GB): the service stops the session gracefully there and also passes a larger `-M`
  backstop plus a tiered `maxHeartbeats` default to Lean.
- Python gets worker-side soft limits (22% of total RAM, capped by 60% free) and hard limits (32%,
  at most 3 GB). The kernel monitor raises `MemoryError` in the running cell above the soft limit;
  at the hard limit either the kernel writes a `worker_exit_reason` marker and exits, or the
  service's independent RSS watchdog kills the worker if a native C call is stuck. The notebook
  document and completed outputs remain in the UI.

## Chatbot / LLM API

The chatbot exposes the Lean 4 studio through the `math_lean_*` VLM tools (subject to the per-tool
Allow/Ask/Deny policy under the **Lean 4** pane). For a user request to prove or formalize
something, the model calls `math_lean_create_proof` with a concise `title` and complete Lean 4
`source`, plus optional `file`, `color`, `toolchain`, `server_url` and `open_studio`. That creates
the project, entry `.lean` file, and coloured proof icon on the active page or infinite canvas, and
opens the floating studio so the bundled Core/Std runtime can check it and update the icon and
Infoview live. `math_lean_create_project` remains available for empty/general projects, and
`math_lean_get_source`, `math_lean_set_source`, `math_lean_add_file`, `math_lean_check`,
`math_lean_open_project`, `math_lean_list_projects`, `math_lean_insert_markdown` and
`math_lean_insert_snapshot` support follow-up work. Tool results include the actual title, colour,
file name, placed icon state, backend and current status; the model is instructed not to claim a
proof is Verified unless the project status says verified.

## Canvas icons

Each Lean project can have its own coloured canvas icon on paged notes and infinite `.pcanva`
canvases. The icon stores a project id, display name, colour and live status; the project sources
and files are stored in the note/canvas manifest (`lean_projects`, with CanvasCodec support for
`.pcanva`). Tapping the icon opens the floating studio; the selection bar can open or edit the
icon; renaming/recolouring is undoable.

## Limits

- The APK ships **Core Lean 4 + Std only**. Mathlib is an opt-in pack download (see above); the
  pack is pinned to the Lean v4.37.1 githash and must be rebuilt when Lean is upgraded.
- The runtime is `arm64-v8a` only, matching the app's supported ABI.
- Built-in checking requires `LEAN_PATH` to find matching Core/Std `.olean` files; mismatched
  Lean versions are rejected by the runtime manifest/build pin.
- The Mathlib pack contains compiled artifacts; the separate optional source archive enables a
  source-excerpt Definition preview. There is no full source editor/browser inside the studio yet,
  and Init/Std sources are not bundled.
- Measured on the arm64 test device (5.8 GB RAM): verifying a single
  `import Mathlib.Tactic.Ring` proof produced a Lean worker PSS of about 1.8 GB, nearly all
  anonymous heap. The 600–800 MB memory target is therefore **not met** for this tactic closure;
  the warning thresholds and Compact/Standard tiering intentionally treat it as heavy. The UI
  process stayed around 0.2 GB while the worker was running. Smaller targeted imports and
  Companion servers remain the right choice for memory-constrained devices until the Lean heap
  itself can be reduced (the import set, Lean 4.37 module/IR loading, and server options are the
  next things to benchmark).
- The memory guards are protective ceilings, not a way to make the 1.8 GB Ring heap smaller:
  Compact devices will warn/stop such a session rather than let Android kill the UI.
