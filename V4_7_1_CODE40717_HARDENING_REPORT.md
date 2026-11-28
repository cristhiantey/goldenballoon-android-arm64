# Golden Balloon V4.7.1 — code 40717: hardening report

## Provenance and scope

**Important provenance note:** the PATCH17 ZIP mentioned in the task was not present in the accessible files for this run. The source tree available to edit was `GoldenBalloon-V4.7.1-PATCH16-SOURCE.zip`; this output is therefore a complete hardened source bundle **derived from PATCH16**, not a claim that PATCH17 itself was opened or compared. Supply PATCH17 for a precise PATCH16→PATCH17 reconciliation.

- Visible application version: `V4.7.1` (unchanged)
- Android `versionCode`: `40717` (increased; build wrapper rejects codes <= 40716)
- Package/application ID: `org.goldenballoon.mobile` unchanged
- Release signing policy: unchanged. Release build still requires the authorized original keystore/alias/secrets from environment; no key or signing identity is included in this bundle.
- No security validation was removed: download SHA-256 / file magic / path safety / supported-ROM SHA-256 and asset-table validation remain enforced.

## 1. Store LOW_MEMORY crash — root causes and changes

### Root causes confirmed in the available baseline

- `android/app/src/main/AndroidManifest.xml` (baseline application declaration around line 25): no `android:largeHeap` request. The GameActivity runs in `:game` (`GameActivity` declaration around line 32), so the native renderer/ROM and store share that process.
- `android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java:30` (baseline): `Executors.newFixedThreadPool(3)` could decode multiple covers simultaneously. Baseline `GameSettings.java:832-835` made a secondary image gallery with up to four extra photos per card; `:855-859` fetched and decoded images without requested view bounds or a bounded cache.
- The previous path had no coordinated “leave tab / memory-pressure” cancellation policy for all queued/in-flight cover work, and the user-facing crash record could report Android `LOW_MEMORY` without a saved uncaught Java trace.

### Changes

- Added `android:largeHeap="true"`; this is a request to Android, not a guarantee that the OS will grant memory.
- Bounded LRU cover cache (`ModStoreClient`) at at most 1/16 of max heap and at most 8 MiB; images are restricted to <=320×240, sampled based on the actual view bounds, decoded to RGB_565, and downloaded with a hard byte cap.
- One cover image worker; only up to six visible tiles are image targets at once; gallery photos are not loaded by default. Image futures are cancelled and image references/cache trimmed when leaving the store or receiving memory pressure.
- `GameActivity.onTrimMemory/onLowMemory` invokes store cleanup and records process PSS; store UI exposes live heap / PSS observations. These are measurements on the device at runtime, not fabricated benchmark values.
- Catalog response/page/count limits and null-safe JSON field handling prevent unexpectedly huge/malformed catalog documents from allocating unbounded lists.
- Store async/image flows catch `Throwable` at recovery boundaries, write a visible failure state and persist diagnostic detail. `CrashDiagnostics` installs a default uncaught handler, stores `crash-exception-latest.txt` in the app-private files directory, records the stage/memory/PSS and preserves delegation to the prior handler.

## 2. XDelta — root causes and changes

### Root causes confirmed in the available baseline

- `platform/android/legacy_delta_jni.c:84-88` (baseline) allocated exactly `DKR_ROM_SIZE_BYTES` (12 MiB) for decoder output; a bigger valid VCDIFF window/output can fail with `ENOSPC` (standard insufficient-output-space return code) before validation.
- `cmake/gb_legacy_delta.cmake:72-73` (baseline) had `SECONDARY_FGK=0` and `XD3_HARDMAXWINSIZE=16777216` (16 MiB).
- The user-facing path did not reliably distinguish malformed/truncated/wrong-order patches from a too-small output buffer, and ZIP patch chains were not applied as an atomic ordered sequence.

### Changes

- JNI decoder output capacity and `XD3_HARDMAXWINSIZE` are now 64 MiB; DJW, LZMA and FGK are enabled. Error messages name common xdelta3 codes, include numeric code, partial output bytes/capacity, and a likely Spanish-language cause.
- ROM input accepts z64/v64/n64 byte orders through the shared normalizer. The first chain step still requires the exact supported clean DKR US 1.1 image (including SHA-256); EU/US 1.0, truncated files, modified first-step ROMs, invalid VCDIFF magic or invalid asset tables are rejected. The source ROM is never overwritten.
- ZIP files may contain up to 32 patch steps; order is read from `patches.txt`/`patches.manifest`, otherwise numeric filename order is used. Path traversal, entry count, archive size, patch size and VCDIFF magic are checked. Each intermediate step is validated before the final output is atomically committed; a failed step leaves the installed result/ROM unchanged.
- Output memory is zeroed only over the written range rather than touching all 64 MiB after a normal 12 MiB patch.

### Explicit expanded-ROM limitation

The decoder can now *decode* up to 64 MiB, but the present game runtime is explicitly 12 MiB-only: `platform/rom_validation.c:83-96`, `platform/rom_io.c:109-115`, and Android ROM inspection paths allocate/read exactly `DKR_ROM_SIZE_BYTES`. Therefore this patch intentionally rejects a successful XDelta result that is not exactly 12 MiB, with a clear diagnostic, before enabling it. It would be unsafe to silently accept a 16 MiB output without adapting and testing every native ROM loader, asset offset, and runtime consumer. Full expanded-ROM runtime support is **not claimed** here.

## 3. P2P and room creation — root causes and changes

### Root causes confirmed in the available baseline

- `android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java:508-510` (baseline) initialized the server field to an empty preference. The room-creation branch around `:603-608` refused to create a public Internet room if the field was empty, with no compiled default.
- `InternetRoomApi.java:31` (baseline) used 7-second connect/read timeouts; `:48` used 4.5 seconds for GET, shorter than a Render free-service cold start.
- `server/p2p-signaling/render.yaml:7` declares `plan: free`; this is deploy configuration, not proof that a public service has been deployed or that its DNS/health endpoint currently exists.
- Previous POST retries did not use idempotency, so a lost HTTP response could create duplicate rooms when the client retried.

### Changes

- Build-time `GB_SIGNALING_URL` and generated `BuildFeatures.SIGNALING_URL` provide an HTTPS default; the user’s saved URL remains an override. The default hostname is a configuration placeholder until that Render service is deployed and checked. Public global matchmaking requires a real shared server; it cannot work from an empty/nonexistent endpoint.
- Before create/join/quick-match, the client warms `/health` with a bounded backoff and reports `Despertando servidor…`. Connect/read timeouts are 15s/30s, response JSON is size-limited, and transient network/5xx/502/503 errors retry up to three attempts. Diagnostics distinguish DNS, TLS, timeout/no internet and HTTP status/server body.
- Each logical POST reuses one `Idempotency-Key` across retries. The Node service caches a bounded set of successful responses (TTL and count cap) so a retry returns the same room response rather than creating a second room. CORS allows the idempotency header.
- The existing lobby and room API continues to filter by build/mode/capacity/ROM fingerprint, names and room token; the tested server handles 2–4 capacity constraints and quick match. `render.yaml` and server README include deployment/configuration guidance.
- Added a no-signaling LAN/hotspot fallback which returns a real `GBLAN://IP:port` invitation and uses `NativeRoom` to connect on the same LAN. It is a **LAN, two-player fallback**, not a global room code and not cross-NAT Internet discovery.

### Explicit networking limitations

- The signaling service is **not deployed or externally health-checked by this task**. The default Render address must be deployed and verified, or pass `GB_SIGNALING_URL=https://YOUR_HOST` during build.
- UDP loopback, server create→join-by-code and the native UDP peer/token/route packet test pass locally, but no Android device-to-device NAT traversal was available. TURN is not implemented by this patch. Existing transport uses native direct UDP when its peer route is validated and existing relay fallback otherwise; this is not a standards-complete ICE/TURN implementation, and symmetric NAT/CGNAT may still require an external TURN-capable relay. A “LAN code” cannot be used across the public Internet.

## Files changed

The full-source ZIP contains all project source plus this report. The companion modified-files ZIP contains each complete changed file (not diffs/snippets), plus newly added tests and report. The high-level changed/added paths are:

- `android/app/src/main/AndroidManifest.xml`
- `android/app/src/main/java/org/goldenballoon/mobile/CrashDiagnostics.java`
- `android/app/src/main/java/org/goldenballoon/mobile/GameActivity.java`
- `android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java`
- `android/app/src/main/java/org/goldenballoon/mobile/InternetRoomApi.java`
- `android/app/src/main/java/org/goldenballoon/mobile/LegacyDelta.java`
- `android/app/src/main/java/org/goldenballoon/mobile/LegacyModManager.java`
- `android/app/src/main/java/org/goldenballoon/mobile/ModStoreClient.java`
- `android/app/src/main/java/org/goldenballoon/mobile/NativeRoom.java`
- `cmake/gb_legacy_delta.cmake`
- `platform/android/legacy_delta_jni.c`
- `server/p2p-signaling/README.md`
- `server/p2p-signaling/server.js`
- `server/p2p-signaling/render.yaml` is retained as deployment configuration; do not infer a live deployment from it.
- `test/server/signaling.test.js`
- `tests/test_v41_p2p_udp_loopback.c`
- `tests/test_v471_patch_40717_robustness.py` (new)
- `tools/android/build_v47.sh`
- `tools/android/package_sdk.py`
- `tools/android/test_signaling_udp_integration.py` (new)
- `tools/android/test_xdelta_compat_matrix.py` (new)
- Several historical static contract tests were updated to assert the current source/version contracts.

## Test results from this environment

- `python3 -m py_compile tools/android/package_sdk.py tools/android/test_xdelta_compat_matrix.py tools/android/test_signaling_udp_integration.py tests/test_v471_patch_40717_robustness.py`: passed.
- `python3 -m pytest -q`: **37 passed**.
- `node --test test/server/signaling.test.js`: **6 passed, 0 failed** (includes idempotent create-room retry).
- `python3 tools/android/test_signaling_udp_integration.py`: **passed** create room → join by code → native UDP packet with route/token validation; local loopback only.
- Java parser-only check on eight modified Java sources: **PARSE OK**. This is syntax checking, not Android compilation/type-checking.
- `gcc -std=c11 -O2 -Wall -Wextra -Wno-unused-function tests/test_v41_p2p_udp_loopback.c -o /tmp/test_v41_p2p_udp_loopback && /tmp/test_v41_p2p_udp_loopback`: **passed**.
- `python3 tools/android/test_xdelta_compat_matrix.py`: **SKIPPED (exit 77)** because no `xdelta3` executable is installed; none of the real compression-matrix cases are claimed as passed.
- Requested Android build attempt failed before compilation while downloading `SDL2-2.32.8.tar.gz`: DNS/network error `Temporary failure in name resolution`. `ANDROID_HOME`/`ANDROID_SDK_ROOT`, Android SDK platform `android.jar`, and NDK tools were not available in this environment. No APK was built.

## Build command

Set the real public HTTPS signaling URL before release packaging (or use the deployed Render hostname once verified):

```bash
GB_ANDROID_ABIS=arm64-v8a,armeabi-v7a \
GB_VERSION_CODE=40717 \
GB_SIGNALING_URL=https://YOUR_DEPLOYED_HOST \
./tools/android/build_v47.sh
```

To perform an authorized release build, set `GB_RELEASE_BUILD=1` and supply `GB_SIGNING_KEYSTORE`, `GB_SIGNING_ALIAS`, `GB_SIGNING_STORE_PASSWORD` (and `GB_SIGNING_KEY_PASSWORD` if the key password differs) through the existing secret-manager/environment flow. The original release keystore is not included. Do not use a different signing key to overwrite an existing installation.

## Not verified here

1. Full Android/NDK compilation and APK install because dependencies could not be downloaded and Android SDK/NDK were absent.
2. The real xdelta3 none/DJW/LZMA/FGK test matrix, because the binary was unavailable.
3. Runtime `LOW_MEMORY` behavior on target devices, heap/PSS measurements under the actual native renderer, and whether `largeHeap` materially improves a particular device.
4. Real Internet P2P on separate devices, STUN behavior across carriers/NAT types, relay recovery under packet loss, and 3-/4-player end-to-end gameplay.
5. Deployment health and availability of the default signaling URL; it needs a real deployment.
6. TURN operation; no TURN server/configuration was added.
7. Full expanded-ROM runtime support; outputs other than 12 MiB are deliberately refused because the engine loaders are 12 MiB fixed-size.
