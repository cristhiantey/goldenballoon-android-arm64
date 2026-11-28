# Golden Balloon V4.7.1 — PATCH18 audit and verification report

**Date:** 2026-10-28  
**Source baseline:** `GoldenBalloon-V4.7.1-CODE40717-HARDENED-FULL-SOURCE-DERIVED-PATCH16.zip`  
**Android package identity:** visible version remains `V4.7.1`; source build version code incremented from `40717` to `40718`.

## Executive result

PATCH18 applies focused changes to store thumbnail sizing/lifecycle, protects concurrent image-cache trimming, adds source-level regression tests, and removes *user-facing private-room invite-code create/join flows* from both the Android settings overlay and native P2P menu. The signaling service explicitly answers HTTP 410 (`private_rooms_disabled`) for the old create/join-by-code endpoints. Local/LAN and Bluetooth paths, plus the existing quick-match code path, are retained.

This is **not a claim that all reported crashes have a proven root cause**. The uploaded crash reports do not contain a native tombstone/backtrace demonstrating that the store or a specific character caused the exit. They include low-memory exits with sampled PSS/RSS values, and separate “REMOVE TASK” records that are not crashes. The source contains existing bounds/eligibility guards for custom characters; no character-specific code was rewritten without a reproducing trace. Source-level guards and fallback/error paths are now covered by tests, but every model has not been run on an Android device.

## Audit findings and changes

### Store images and lifecycle

- Store cover area changed from a 126 dp strip to an 84 dp thumbnail frame. Images use `FIT_CENTER`; this preserves aspect ratio and avoids the previous `CENTER_CROP` behavior that clipped cover art.
- Decode target is bounded to at most 480 × 270 pixels and uses `RGB_565`; this improves thumbnail clarity over the prior 320 × 240 cap while keeping a hard pixel/heap cost limit. Source downloads remain limited to 4 MiB, image dimensions are checked before decode, and a single executor queues visible work (maximum six active/visible tasks in the store loader).
- Fixed cache lookup order: repeated cards sharing a URL can now reuse the cached bitmap before the “already attempted” URL guard suppresses another request.
- Worker callbacks remove the task-map entry only when the callback belongs to that same future, and only update a view if its generation and URL tag are still current. That blocks late callbacks from removing a newer task or updating a recycled/rebound view.
- Cache trimming advances an epoch. A download started before a memory trim cannot repopulate the cache after the trim, and it discards its decoded bitmap if cancelled or if the epoch changed.
- On leaving/rebuilding the store and on host pause, pending requests are cancelled, view-held image references are cleared, and the bounded bitmap cache is trimmed. On resume, only visible thumbnails are queued again. The cache budget remains capped at 8 MiB and at 1/16 of the Java heap (with a 1 MiB minimum).

These corrections address concrete store lifecycle issues found in code inspection, but no profiler/heap dump from a reproducible crash was supplied, so they do not prove that every past low-memory exit was caused by the store.

### Character selection and custom assets

- Static audit confirmed existing checks for player-index bounds, catalog-index validity, renderer support, character playability gates, and staged/transactional publication. The runtime prepares a selection before publishing it and cleans staged resources on failure. The native selector reports a selection error and clears/rebuilds the assignments rather than assuming the invalid asset loaded.
- Registry limits the catalog and ignores unusable entries; custom roster cursor/index operations are bounds-checked.
- PATCH18 adds regression contracts around these existing guards. There is no supplied crash stack pinpointing a model, skin, or animation, and the entire installed mod/character catalog has not been exercised on a device. Do not read this report as a certification that every third-party asset is compatible.

### Private rooms, matchmaking, and networking

- Removed the UI controls for creating a private room code and joining by pasted code. The native P2P menu now presents quick-match, player/options, and back, with a visible statement that private code rooms are disabled. The Java/native bridge also reports that private-code flows are unavailable instead of launching the old operation.
- The signaling service returns HTTP 410 `private_rooms_disabled` for `POST /v1/rooms` and `POST /v1/rooms/join`; no fake code is presented as a successful private-room creation.
- Existing quick-match endpoints and internal queue/session identifiers remain because their flow depends on them. The internal ID is no longer presented as a private invitation. LAN and Bluetooth controls are retained.
- The source has an HTTP signaling plane and native AemuPostoffice/UDP gameplay transport; they are separate protocols. The existing direct-UDP path plus a configured third-party candidate is not equivalent to WebRTC ICE/TURN, and a successful signaling response does not prove that gameplay packets cross NAT/CGNAT. The configured public signaling hostname could not be DNS-resolved from this environment during the audit. Public deployment state therefore remains unverified.
- No coturn integration is claimed. coturn speaks STUN/TURN; the current game does not implement a compatible ICE/TURN allocation/client path. Pointing the current native transport at a TURN hostname would not make it work. A compatible transport/client adaptation and two-device network test are required before re-enabling private rooms.

## Free hosting and relay evaluation

- **Render Free** is the best low-friction option among the reviewed services for hosting the Node.js *signaling API only*: the official docs say free web services spin down after 15 minutes without inbound traffic, may need about one minute to wake, receive 750 free instance hours/workspace/month, and use ephemeral disk. The published quota/overage behavior can suspend services without a payment method or bill overage if a payment method is attached. This is not suitable as a guaranteed always-on production dependency. Docs: https://render.com/docs/free and https://render.com/docs/faq .
- **Cloudflare Workers Free** documents 100,000 requests/day, 10 ms CPU per request, 128 MB memory, and up to 50 subrequests per request. It can be evaluated for an adapted HTTP/WebSocket signaling API, but does not provide the game's current inbound UDP packet relay. Docs (limits last updated 2026-10-12): https://developers.cloudflare.com/workers/platform/limits/ .
- **coturn** is open source and appropriate for STUN/TURN-based ICE/WebRTC clients, but is not a drop-in native game relay here. Official project and port examples: https://github.com/coturn/coturn . A VM still has hosting, firewall, credentials, abuse, and availability obligations.
- **Oracle Cloud Free Tier** may offer eligible free compute, but registration/verification/card requirements and regional availability can vary, and overages/upgrades can introduce costs. It is not described here as a universal no-card, always-free option. Docs: https://www.oracle.com/cloud/free/ and https://docs.oracle.com/en-us/iaas/Content/FreeTier/freetier.htm .

**Decision:** no provider/relay was integrated as a verified native gameplay relay. Keep private rooms disabled until the signaling host and game data plane are demonstrated on two devices on separate outside networks. Do not put relay credentials or server secrets in the APK.

## Modified files

### Android app / store

- `android/app/src/main/java/org/goldenballoon/mobile/GameActivity.java` — store lifecycle pause/resume hooks; private room bridge actions report unavailable.
- `android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java` — compact proportional thumbnails, safer lazy loading/callback checks, release/cancel on relevant lifecycle transitions, removed private room-code controls.
- `android/app/src/main/java/org/goldenballoon/mobile/ModStoreClient.java` — thumbnail decode cap adjusted to 480×270, epoch guard prevents post-trim cache repopulation.
- `android/app/src/main/java/org/goldenballoon/mobile/LauncherActivity.java` — PATCH18 release note/feature availability wording.

### Native game, signaling, build and tests

- `game/src/menu.c` — native online menu no longer offers private invite-code creation/join.
- `server/p2p-signaling/server.js` — explicit HTTP 410 for private-room creation/join endpoints while leaving quick matchmaking intact.
- `server/p2p-signaling/test/server.test.js` — contract tests for disabled private-room endpoints and continuing matchmaking.
- `server/p2p-signaling/README.md` — updated code/hosting notes, limits, relay protocol boundary, and free-tier research.
- `tools/android/build_v47.sh` — default patch version code 40718 and guard against reusing 40717.
- `tools/android/package_sdk.py` — package version code defaults to 40718 while visible app version remains V4.7.1.
- `tests/test_patch18_stabilization.py` — new source contracts for store, characters, private-room controls, and versioning.
- `tests/test_v45_android_contracts.py`
- `tests/test_v45_features.py`
- `tests/test_v471_patch_40717_robustness.py`
- `tests/test_v47_patch_40703.py`
- `tests/test_v47_patch_40704.py`
- `tests/test_v47_patch_40705.py`
- `tests/test_v47_patch_40706_mods.py`
- `tests/test_v47_patch_40707_rocket_lifecycle.py`
- `tests/test_v47_patch_40708_rocket_visibility.py`
- `tests/test_v47_patch_40709_tracks.py`
- `tests/test_v47_patch_40710_content_import.py`
- `tests/test_v47_patch_40711_gameplay_texture_optimization.py`
- `tests/test_v47_patch_40712_mod_manager.py`
- `tests/test_v47_patch_40713_store_legacy.py`
- `tests/test_v47_patch_40714_p2p_direct_local.py`
- `tests/test_v47_patch_40715_global_matchmaking.py`
- `tests/test_v47_patch_40716.py`

Some historical regression contracts were updated to assert PATCH18's incremented code and newly-disabled private-room behavior rather than the superseded V4.7.1 version-code/private-code contract.

## Verification results

- `python3 -m pytest -q tests --disable-warnings --maxfail=1` — **34 passed** (source-level/static regression tests).
- `cd server/p2p-signaling && npm test` — **19 passed, 0 failed** (Node signaling/matchmaking unit tests).
- Shell/Python/Node syntax checks are included in the final packaging validation where available.
- CMake/native configure attempt: **blocked**, because the container lacks the SDL2 pkg-config package (`Package 'sdl2' ... not found`). Native gameplay tests were consequently not built or run.
- Android APK build: **not performed successfully**. The actual build-wrapper attempt failed while fetching the pinned SDL2 source (`Unable to download SDL2-2.32.8.tar.gz`; DNS resolution failure after four tries). Independently, no Android SDK/NDK installation is present (`ANDROID_HOME`/`ANDROID_SDK_ROOT` unset and standard SDK locations absent), so API 35 / NDK 28.2.13676358 / build-tools dependencies cannot be satisfied here. External DNS also prevented validating the configured public service.
- No Android emulator/device instrumentation, repeated store open/close heap profiling, all-character asset sweep, LAN/Bluetooth hardware session, two-device private-room test, or cross-NAT gameplay relay test was performed.

The attached `GoldenBalloon-Android-multiabi-debugv4.71.apk` belongs to the source baseline and is **not** a PATCH18 APK. Do not install or label it as PATCH18.

## Build instructions

1. Install Android SDK platform/build tools API 35, NDK `28.2.13676358`, CMake `3.22.1`, Java, SDL2 and the project's other declared native dependencies as specified in the existing build scripts/docs.
2. Set `ANDROID_HOME`/`ANDROID_SDK_ROOT` to the installed SDK and configure `GB_SIGNALING_URL` only if you have deployed the server behind HTTPS.
3. Build arm64 and 32-bit ARM debug variants from the repository root with:

   ```bash
   GB_VERSION_CODE=40718 GB_VERSION_NAME=V4.7.1 GB_ANDROID_ABIS=arm64-v8a,armeabi-v7a ./tools/android/build_v47.sh
   ```

4. Run `python3 -m pytest -q tests` and `(cd server/p2p-signaling && npm test)`.
5. Before re-enabling private rooms, confirm health/API responses from a public host, then capture a successful two-device session on separate networks that synchronizes actual game input packets through direct UDP and, separately, through an explicitly implemented compatible relay path. Also test timeout, cancellation, reconnect, invalid codes and server loss.
