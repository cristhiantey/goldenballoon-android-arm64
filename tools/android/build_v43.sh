#!/usr/bin/env bash
# Reproducible Android V4.3 build wrapper. Release signing material must stay external.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"
export GB_VERSION_CODE="${GB_VERSION_CODE:-40300}"
export GB_VERSION_NAME="${GB_VERSION_NAME:-V4.3}"
ABIS="${GB_ANDROID_ABIS:-arm64-v8a,armeabi-v7a}"
JOBS="${GB_BUILD_JOBS:-2}"
ARGS=(--sdk-only --install-sdk --abis "$ABIS" --jobs "$JOBS")
if [[ "${GB_RELEASE_BUILD:-0}" == "1" ]]; then
  : "${GB_SIGNING_KEYSTORE:?Set GB_SIGNING_KEYSTORE to the authorized original release keystore}"
  : "${GB_SIGNING_ALIAS:?Set GB_SIGNING_ALIAS to the original release key alias}"
  : "${GB_SIGNING_STORE_PASSWORD:?Set GB_SIGNING_STORE_PASSWORD in the environment/secret manager}"
  ARGS+=(--release)
fi
if [[ ! "$GB_VERSION_CODE" =~ ^[0-9]+$ ]] || (( GB_VERSION_CODE <= 40200 )); then
  echo "GB_VERSION_CODE must be numeric and greater than V4.2 code 40200." >&2
  exit 2
fi
printf 'Golden Balloon V4.3: ABI=%s jobs=%s versionCode=%s release=%s\n' \
  "$ABIS" "$JOBS" "$GB_VERSION_CODE" "${GB_RELEASE_BUILD:-0}"
exec python3 tools/android/build.py "${ARGS[@]}"
