# On-device Lean 4 runtime

The Lean 4 studio supports three backends:

1. **Offline only** — editor, file management, snapshots and exports without a compiler.
2. **Companion PC / cloud** — `wss://…/websocket/<project>` (lean4web/self-hosted) or a loopback
   port-forward. Optional, for Mathlib and heavy projects.
3. **Built-in on-device (default when packaged)** — the bundled `arm64-v8a` Lean 4 compiler
   (`liblean.so`, `lean --server`) with Core Lean 4 + Std `.olean` files, run completely offline
   with direct stdio LSP. No Termux, server URL or WebSocket is needed. The legacy Termux/proot
   loopback endpoint remains available as a fallback when no bundled runtime is present.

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

- `LeanLocalRuntime.start(context)` runs off the main thread, locates
  `nativeLibraryDir/liblean.so`, extracts `assets/lean/olean.zip` and the UTC timezone asset once
  into `filesDir/lean/` using the bounded ZIP reader, and starts `liblean.so --server` with
  `LEAN_PATH`, `LEAN_HOME`, `HOME`, `TMPDIR`, `TZ` and `LD_LIBRARY_PATH` set.
- `LeanLspClient.local(session, onState)` speaks LSP JSON-RPC with Content-Length framing
  directly over the process's stdin/stdout. There is no listener socket or WebSocket for the
  built-in backend.
- The existing Infoview shows goals and diagnostics. A proof is marked **Verified** only after the
  server publishes diagnostics for the current document version with no errors, no `sorry`/`admit`,
  no custom `axiom` declarations, and at least one theorem/lemma/example/def/abbrev.
- Minimizing or closing the floating studio sends LSP shutdown, destroys the process and removes
  its temporary work directory.

## Canvas icons

Each Lean project can have its own coloured canvas icon on paged notes and infinite `.pcanva`
canvases. The icon stores a project id, display name, colour and live status; the project sources
and files are stored in the note/canvas manifest (`lean_projects`, with CanvasCodec support for
`.pcanva`). Tapping the icon opens the floating studio; the selection bar can open or edit the
icon; renaming/recolouring is undoable.

## Limits

- Initial bundle ships **Core Lean 4 + Std only**. Full Mathlib is too large for the release APK
  and is planned as a later opt-in download pack.
- The runtime is `arm64-v8a` only, matching the app's supported ABI.
- Built-in checking requires `LEAN_PATH` to find matching Core/Std `.olean` files; mismatched
  Lean versions are rejected by the runtime manifest/build pin.
