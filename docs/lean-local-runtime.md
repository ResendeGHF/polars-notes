# Hybrid on-device Lean 4 runtime

The Lean 4 studio supports three backends:

1. **Offline only** — editor, file management, snapshots and exports without a compiler/LSP.
2. **Companion PC / cloud** — `wss://…/websocket/<project>` (lean4web/self-hosted) or a loopback port-forward. Use this for Mathlib and heavy multi-file projects.
3. **On-device offline** — either a packaged built-in native runtime (Core Lean 4 + Std, fully offline) or an external loopback server (Termux + proot-distro) at `ws://127.0.0.1:8080/websocket/mathlib`.

## Packaging the built-in runtime

The repo includes a wrapper script that downloads the host Lean v4.33.0 stage0, clones
[`saviorand/lean4-android`](https://github.com/saviorand/lean4-android), cross-compiles the
Android stage1 (runtime + Core/Std + compiler), and installs the artifacts exactly where the app
expects them:

```bash
# Requirements: Android NDK, GNU make, CMake, Ninja, git, python3, curl, zstd, tar; ~12 GB disk
ANDROID_NDK_HOME=/path/to/android-ndk scripts/build-lean4-android.sh
```

Outputs:

- `app/src/main/jniLibs/arm64-v8a/liblean.so` (the cross-compiled `lean` executable)
- `app/src/main/jniLibs/arm64-v8a/libleanshared.so` plus any needed sibling shared libraries
- `app/src/main/assets/lean/olean.zip` containing `lib/lean/Init` and `lib/lean/Std` `.olean` files

The app accepts these optional build artifacts; when they are absent the built-in tier reports
"runtime not packaged" and the loopback/companion options keep working.

### 1. Native server binary

Cross-compile Lean 4 for `aarch64-linux-android` (for example with the
[`saviorand/lean4-android`](https://github.com/saviorand/lean4-android) recipe) and place the
`lean` executable at:

```
app/src/main/jniLibs/arm64-v8a/liblean.so
```

Android 10+ forbids executing files from normal app data under W^X, but files extracted from
`jniLibs` into `applicationInfo.nativeLibraryDir` are executable. The module already sets
`packaging.jniLibs.useLegacyPackaging = true`, which makes AGP emit
`android:extractNativeLibs="true"` in the merged manifest, so the library is extracted on install.

### 2. Core/Std `.olean` files

Bundle the library files in an optional asset archive:

```
app/src/main/assets/lean/olean.zip
```

The archive may contain `lib/lean/Init/...`, `lib/lean/Std/...` (or a wrapper directory);
the app extracts it once into `filesDir/lean/` using the shared bounded ZIP reader (safe
paths, entry/size/ratio limits). Advanced builds may instead pre-populate `filesDir/lean/`
directly (for example in a test/debug build).

## Runtime flow

- `LeanLocalRuntime.start(context)` (off the main thread) locates
  `nativeLibraryDir/liblean.so`, prepares `filesDir/lean`, starts
  `liblean.so --server` with `LEAN_PATH` pointing at the Core/Std `.olean` root and
  `LEAN_HOME` at the runtime directory.
- A tiny loopback-only RFC 6455 WebSocket server (`LeanLocalWebSocketBridge`) on
  `127.0.0.1:<ephemeral>` accepts one client, requires a random per-session path token
  (`/lean/<token>`), upgrades the handshake and translates WS JSON-RPC text messages to LSP
  `Content-Length` framed stdin/stdout messages (and back).
- The existing `LeanLspClient` connects to that loopback URL; minimizing or closing the
  floating studio closes the socket, destroys the process and deletes its temporary work dir.
- The selected backend is stored additively in the note manifest (`backend_mode`); built-in
  local mode is `backend_mode = "on_device"` with an empty `server_url`.

## Limits and expected behaviour

- **Core Lean 4 + Std** are realistic on modern ARM64 tablets (hundreds of MB RAM).
- **Full Mathlib** is not packaged: several GB of `.olean` files and 4–6 GB elaboration spikes
  can trigger Android's low-memory killer. Use the Companion tier for Mathlib projects.
- The runtime is arm64-v8a only, matching the app's supported ABI.
- No network socket is exposed beyond `127.0.0.1`; the random path token prevents other apps
  from driving the local server.
