#!/usr/bin/env bash
# Compile only the two Android ARM64 engine shared libraries. No APK/Java/D8 packaging.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"

ABI=arm64-v8a
NDK_VERSION=28.2.13676358
SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
NDK_ROOT="${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}"
if [[ -z "$NDK_ROOT" && -n "$SDK_ROOT" ]]; then
  NDK_ROOT="$SDK_ROOT/ndk/$NDK_VERSION"
fi
if [[ -z "$NDK_ROOT" || ! -f "$NDK_ROOT/build/cmake/android.toolchain.cmake" ]]; then
  cat >&2 <<MSG
Android NDK $NDK_VERSION was not found.
Set ANDROID_HOME/ANDROID_SDK_ROOT (with ndk/$NDK_VERSION installed), or
set ANDROID_NDK_HOME/ANDROID_NDK_ROOT to the NDK root. This script builds
native libraries only; it does not create an APK.
MSG
  exit 2
fi
NDK_PROPS="$NDK_ROOT/source.properties"
if [[ ! -f "$NDK_PROPS" ]] || ! grep -q "Pkg.Revision = $NDK_VERSION" "$NDK_PROPS"; then
  echo "Expected NDK $NDK_VERSION; source.properties under $NDK_ROOT does not match." >&2
  exit 2
fi

HOST_TAG="$(uname -s)"
case "$HOST_TAG" in
  Linux) HOST_TAG=linux-x86_64 ;;
  Darwin) HOST_TAG=darwin-x86_64 ;;
  *) echo "Unsupported build host: $(uname -s)" >&2; exit 2 ;;
esac
NDK_LLVM="$NDK_ROOT/toolchains/llvm/prebuilt/$HOST_TAG/bin"
SDK_CMAKE="${SDK_ROOT:+$SDK_ROOT/cmake/3.22.1/bin/cmake}"
SDK_NINJA="${SDK_ROOT:+$SDK_ROOT/cmake/3.22.1/bin/ninja}"
CMAKE_BIN="${ANDROID_CMAKE:-${SDK_CMAKE:-}}"
NINJA_BIN="${ANDROID_NINJA:-${SDK_NINJA:-}}"
if [[ -z "$CMAKE_BIN" || ! -x "$CMAKE_BIN" ]]; then CMAKE_BIN="$(command -v cmake || true)"; fi
if [[ -z "$NINJA_BIN" || ! -x "$NINJA_BIN" ]]; then NINJA_BIN="$(command -v ninja || true)"; fi
if [[ -z "$CMAKE_BIN" || ! -x "$CMAKE_BIN" || -z "$NINJA_BIN" || ! -x "$NINJA_BIN" ]]; then
  echo "CMake and Ninja are required. Set ANDROID_CMAKE and ANDROID_NINJA if needed." >&2
  exit 2
fi
if [[ ! -x "$NDK_LLVM/llvm-readelf" ]]; then
  echo "NDK llvm-readelf not found: $NDK_LLVM/llvm-readelf" >&2
  exit 2
fi

# Downloads/unpacks only pinned source dependencies; this call never packages an APK.
python3 tools/android/build.py --prepare

BUILD_DIR="$ROOT/out/native-$ABI"
"$CMAKE_BIN" -S "$ROOT" -B "$BUILD_DIR" -G Ninja \
  -DCMAKE_MAKE_PROGRAM="$NINJA_BIN" \
  -DCMAKE_TOOLCHAIN_FILE="$NDK_ROOT/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI="$ABI" \
  -DANDROID_PLATFORM=android-26 \
  -DANDROID_STL=c++_shared \
  -UANDROID_ARM_NEON \
  -DCMAKE_BUILD_TYPE=RelWithDebInfo
for define in VERSION_us_v80 VERSION_us_v77; do
  grep -q "$define" "$BUILD_DIR/build.ninja" || {
    echo "CMake build graph is missing profile define: $define" >&2
    exit 1
  }
done
"$CMAKE_BIN" --build "$BUILD_DIR" --target mdkr64 mdkr64_us10 --parallel "${GB_BUILD_JOBS:-2}"

for entry in "libmain.so:us.v80" "libmain_us10.so:us.v77"; do
  lib="${entry%%:*}"
  profile="${entry##*:}"
  file="$BUILD_DIR/$lib"
  if [[ ! -f "$file" ]]; then echo "Expected native library missing: $file" >&2; exit 1; fi
  header="$("$NDK_LLVM/llvm-readelf" -h "$file")"
  grep -q 'Class:.*ELF64' <<<"$header" || { echo "$lib is not ELF64" >&2; exit 1; }
  grep -q 'Machine:.*AArch64' <<<"$header" || { echo "$lib is not AArch64" >&2; exit 1; }
  python3 - "$NDK_LLVM/llvm-readelf" "$file" "$lib" <<'PYVERIFY'
import subprocess
import sys
readelf, path, name = sys.argv[1:]
text = subprocess.check_output([readelf, "-lW", path], text=True)
loads = []
for line in text.splitlines():
    fields = line.split()
    if fields and fields[0] == "LOAD":
        try:
            loads.append(int(fields[-1], 16))
        except ValueError:
            pass
if not loads or any(value < 0x4000 for value in loads):
    raise SystemExit(f"{name}: PT_LOAD segments are missing or below 16 KiB alignment: {loads}")
print(f"PASS: {name}: PT_LOAD alignment >= 16 KiB: {loads}")
PYVERIFY
  printf 'PASS: %s => profile=%s, ABI=%s\n' "$file" "$profile" "$ABI"
done

OUT_DIR="$ROOT/out/native-artifacts/$ABI"
mkdir -p "$OUT_DIR"
cp "$BUILD_DIR/libmain.so" "$OUT_DIR/libmain.so"
cp "$BUILD_DIR/libmain_us10.so" "$OUT_DIR/libmain_us10.so"
{
  printf 'Build type: RelWithDebInfo\nABI: %s\nAndroid platform: android-26\nNDK: %s\n' "$ABI" "$NDK_VERSION"
  printf 'libmain.so profile: us.v80 (VERSION_us_v80)\n'
  printf 'libmain_us10.so profile: us.v77 (VERSION_us_v77)\n'
  printf 'APK packaged: no\n'
  if command -v sha256sum >/dev/null 2>&1; then
    sha256sum "$OUT_DIR/libmain.so" "$OUT_DIR/libmain_us10.so"
  else
    shasum -a 256 "$OUT_DIR/libmain.so" "$OUT_DIR/libmain_us10.so"
  fi
} > "$OUT_DIR/BUILD-MANIFEST.txt"
printf '\nNative-only ARM64 build succeeded. Outputs:\n  %s\n  %s\n' \
  "$OUT_DIR/libmain.so" "$OUT_DIR/libmain_us10.so"
