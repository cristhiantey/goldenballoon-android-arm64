#!/usr/bin/env bash
# Reproducible Android V4.8: PATCH36 base + matchmaking corregido (fase de despertar del servidor, cola multi-sala, latencias de relay en el flujo nativo); preserves the dual-engine v77/v80 engines. Release signing material stays external.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"
export GB_VERSION_CODE="${GB_VERSION_CODE:-40800}"
export GB_VERSION_NAME="${GB_VERSION_NAME:-V4.8}"
export GB_SIGNALING_URL="${GB_SIGNALING_URL:-https://goldenballoon-p2p-signaling.onrender.com}"
ABIS="${GB_ANDROID_ABIS:-arm64-v8a,armeabi-v7a}"
JOBS="${GB_BUILD_JOBS:-2}"
ARGS=(--sdk-only --install-sdk --abis "$ABIS" --jobs "$JOBS")
if [[ "${GB_RELEASE_BUILD:-0}" == "1" ]]; then
  : "${GB_SIGNING_KEYSTORE:?Set GB_SIGNING_KEYSTORE to the authorized original release keystore}"
  : "${GB_SIGNING_ALIAS:?Set GB_SIGNING_ALIAS to the original release key alias}"
  : "${GB_SIGNING_STORE_PASSWORD:?Set GB_SIGNING_STORE_PASSWORD in the environment/secret manager}"
  ARGS+=(--release)
fi
if [[ ! "$GB_VERSION_CODE" =~ ^[0-9]+$ ]] || (( GB_VERSION_CODE <= 40799 )); then
  echo "GB_VERSION_CODE must be numeric and greater than 40799 for V4.8 (visible version is V4.8)." >&2
  exit 2
fi
printf 'Golden Balloon V4.8 (base PATCH36 + matchmaking corregido, dual US 1.0/1.1 engines): ABI=%s jobs=%s versionCode=%s release=%s\n' \
  "$ABIS" "$JOBS" "$GB_VERSION_CODE" "${GB_RELEASE_BUILD:-0}"
exec python3 tools/android/build.py "${ARGS[@]}"
