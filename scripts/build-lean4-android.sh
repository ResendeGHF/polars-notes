#!/usr/bin/env bash
#
# Build the optional on-device Lean 4 compiler/runtime (Core + Std) and install it into
#   app/src/main/jniLibs/arm64-v8a/liblean.so (+ companion .so dependencies)
#   app/src/main/assets/lean/olean.zip (lib/lean/Init + lib/lean/Std .olean files)
#
# The heavy cross-compilation is delegated to saviorand/lean4-android (Apache-2.0), which drives
# a host Lean v4.33.0 stage0 and cross-compiles the Android stage1 with the NDK. Requirements:
#   - Android NDK (set ANDROID_NDK_HOME or ANDROID_HOME/ndk/<version>)
#   - GNU make, CMake, Ninja, git, python3, curl, zstd, tar
#   - ~12 GB free disk and a host Lean v4.33.0 toolchain (auto-downloaded if missing)
#
# Usage:
#   scripts/build-lean4-android.sh [--ndk PATH] [--host-toolchain PATH] [--build-dir PATH]
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
BUILD_DIR="${LEAN4_ANDROID_BUILD:-$ROOT/build/lean4-android}"
NDK="${ANDROID_NDK_HOME:-}"
HOST_TOOLCHAIN="${LEAN_HOST_TOOLCHAIN:-$HOME/.elan/toolchains/leanprover--lean4---v4.33.0}"
LEAN_VERSION="4.33.0"
UPSTREAM_URL="https://github.com/saviorand/lean4-android.git"

while [ $# -gt 0 ]; do
  case "$1" in
    --ndk) NDK="$2"; shift 2 ;;
    --host-toolchain) HOST_TOOLCHAIN="$2"; shift 2 ;;
    --build-dir) BUILD_DIR="$2"; shift 2 ;;
    -h|--help) sed -n '2,20p' "$0"; exit 0 ;;
    *) echo "unknown argument: $1" >&2; exit 2 ;;
  esac
done

need() { command -v "$1" >/dev/null 2>&1 || { echo "missing required tool: $1" >&2; exit 1; }; }
need git; need cmake; need ninja; need make; need python3; need curl; need zstd; need tar

if [ -z "$NDK" ]; then
  SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$(sed -n 's/^sdk.dir=//p' "$ROOT/local.properties" 2>/dev/null || true)}}"
  if [ -n "$SDK" ] && [ -d "$SDK/ndk" ]; then
    NDK="$(find "$SDK/ndk" -maxdepth 1 -mindepth 1 -type d | sort -V | tail -1)"
  fi
fi
[ -n "$NDK" ] && [ -d "$NDK" ] || { echo "Android NDK not found; set ANDROID_NDK_HOME or --ndk" >&2; exit 1; }

mkdir -p "$BUILD_DIR"
BUILD_DIR="$(cd "$BUILD_DIR" && pwd)"

# Host Lean v4.33.0 stage0 (only needed to compile Lean sources into Android stage1 artifacts).
if [ ! -x "$HOST_TOOLCHAIN/bin/lean" ]; then
  HOST_DIR="$BUILD_DIR/host-lean"
  if [ ! -x "$HOST_DIR/bin/lean" ]; then
    echo "==> Downloading host Lean v$LEAN_VERSION (stage0) into $HOST_DIR"
    rm -rf "$HOST_DIR"; mkdir -p "$HOST_DIR"
    ARCHIVE="$BUILD_DIR/lean-$LEAN_VERSION-linux.tar.zst"
    [ -f "$ARCHIVE" ] || curl -fL --retry 3 -o "$ARCHIVE" \
      "https://github.com/leanprover/lean4/releases/download/v$LEAN_VERSION/lean-$LEAN_VERSION-linux.tar.zst"
    tar --use-compress-program=unzstd -xf "$ARCHIVE" -C "$HOST_DIR" --strip-components=1
  fi
  HOST_TOOLCHAIN="$HOST_DIR"
fi

# Upstream cross-build recipe.
UPSTREAM="$BUILD_DIR/upstream"
if [ ! -d "$UPSTREAM" ]; then
  echo "==> Cloning saviorand/lean4-android"
  git clone --depth 1 "$UPSTREAM_URL" "$UPSTREAM"
fi

echo "==> Building Lean 4 stage1 for aarch64-linux-android (long; ~5k modules)"
PATH="$(dirname "$(command -v cmake)"):$PATH" \
  bash "$UPSTREAM/scripts/build-stage1.sh" --ndk "$NDK" --host-toolchain "$HOST_TOOLCHAIN" --build-dir "$BUILD_DIR/stage1"

STAGE="$BUILD_DIR/stage1/stage1"
BIN="$STAGE/bin/lean"
LIBDIR="$STAGE/lib/lean"
[ -x "$BIN" ] || { echo "error: stage1/bin/lean was not produced" >&2; exit 1; }
[ -f "$LIBDIR/libleanshared.so" ] || { echo "error: libleanshared.so was not produced" >&2; exit 1; }

JNI="$ROOT/app/src/main/jniLibs/arm64-v8a"
ASSET_DIR="$ROOT/app/src/main/assets/lean"
mkdir -p "$JNI" "$ASSET_DIR"

echo "==> Packaging liblean.so and shared-library dependencies"
cp "$BIN" "$JNI/liblean.so"
NEEDED_TOOLS="$(find "$NDK/toolchains/llvm/prebuilt" -path '*/bin/llvm-readelf' | head -1 || true)"
copy_needed_libs() {
  local elf="$1"
  [ -n "$NEEDED_TOOLS" ] && [ -x "$NEEDED_TOOLS" ] || return 0
  "$NEEDED_TOOLS" -d "$elf" | awk '/NEEDED/{gsub(/[\[\]]/,"",$NF); print $NF}' | while read -r lib; do
    [ -n "$lib" ] || continue
    [ -f "$JNI/$lib" ] && continue
    for candidate in \
      "$LIBDIR/$lib" \
      "$BUILD_DIR/stage1/libuv-build/$lib" \
      "$BUILD_DIR/stage1/openssl-install/lib/$lib" \
      "$(find "$NDK/toolchains/llvm/prebuilt" -path "*/sysroot/usr/lib/aarch64-linux-android/$lib" | head -1 || true)"; do
      if [ -n "$candidate" ] && [ -f "$candidate" ]; then
        cp "$candidate" "$JNI/$lib"
        break
      fi
    done
  done
}
copy_needed_libs "$BIN"
copy_needed_libs "$LIBDIR/libleanshared.so"
# The library is loaded by liblean.so at runtime; keep it beside it in nativeLibraryDir.
[ -f "$JNI/libleanshared.so" ] || cp "$LIBDIR/libleanshared.so" "$JNI/libleanshared.so"
copy_needed_libs "$JNI/libleanshared.so"
chmod +x "$JNI/liblean.so"

echo "==> Packaging Core/Lean + Std .olean files into assets/lean/olean.zip"
rm -f "$ASSET_DIR/olean.zip"
python3 - "$LIBDIR" "$ASSET_DIR/olean.zip" <<'PY'
import os, sys, zipfile
libdir, out = sys.argv[1], sys.argv[2]
roots = ["Init", "Std"]
extra = ["Init.olean", "Std.olean"]
with zipfile.ZipFile(out, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=1) as z:
    count = 0
    for root in roots:
        base = os.path.join(libdir, root)
        if not os.path.exists(base):
            continue
        if os.path.isdir(base):
            for dp, _, files in os.walk(base):
                for f in sorted(files):
                    if not f.endswith((".olean", ".ilean", ".olean.server", ".olean.private")):
                        continue
                    p = os.path.join(dp, f)
                    arc = os.path.join("lib", "lean", os.path.relpath(p, libdir))
                    z.write(p, arc); count += 1
        elif os.path.isfile(base):
            z.write(base, os.path.join("lib", "lean", root)); count += 1
    for name in extra:
        p = os.path.join(libdir, name)
        if os.path.isfile(p):
            z.write(p, os.path.join("lib", "lean", name)); count += 1
    if count == 0:
        raise SystemExit("no Init/Std .olean files found under " + libdir)
print(f"packaged {count} Core/Std library files")
PY

echo
echo "Done."
echo "  $JNI/liblean.so"
echo "  $JNI/libleanshared.so"
echo "  $ASSET_DIR/olean.zip"
echo "Rebuild the app; the Lean studio Backend -> On-device offline will now offer the built-in runtime."
