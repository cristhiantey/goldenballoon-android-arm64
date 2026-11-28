#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# Build the N64 header signature at runtime from escaped bytes. Do not place a
# cartridge signature, byte array, or u32 magic constant in shipped C/C++ code.
ROM_MAGIC="$(printf '\200\067\022\100')"
found=0
while IFS= read -r -d '' file; do
  case "$file" in
    */.git/*|*/.pytest_cache/*|*/__pycache__/*) continue ;;
  esac
  base="${file##*/}"
  case "$base" in
    *.z64|*.v64|*.n64|*.rom|baserom.*)
      echo "FAIL: possible ROM payload in source tree: ${file#"$ROOT"/}" >&2
      found=1
      ;;
  esac
  if grep -aFq "$ROM_MAGIC" "$file" 2>/dev/null; then
    echo "FAIL: N64 cartridge signature found in ${file#"$ROOT"/}" >&2
    found=1
  fi
done < <(find "$ROOT" -type f -print0)
if (( found )); then exit 1; fi
echo "PASS: no ROM images or N64 cartridge signatures in the source tree."
