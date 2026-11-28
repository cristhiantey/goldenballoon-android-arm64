# Golden Balloon V4.7 · PATCH13 — DKR-R Mod Store + Legacy XDelta

## In-game UI
- Reworked Configuración > Mods y texturas into icon-led subpages: Mods, Texturas, Pistas, Tienda and Legacy. This remains part of GameSettings inside the current game activity.
- The new in-game screen is a dedicated five-view interface (Mods, Texturas, Pistas, Tienda and Legacy) with vector drawable category icons, search, filters, requirements, install/play/deactivate/remove actions and progress/status. It replaces emoji-only category labels; catalogue results use vector icons rather than font glyphs.
- The Store adapter reads the public DKR-R catalogue API (`https://dkr-mod-library-api.ross-macgregorbars.workers.dev/v1/catalogue`) with cursor pagination and category filters: tracks, characters, legacy, magic and textures.
- Release download is gated by the DKR-R public release-integrity endpoint `/v1/launcher/releases/{releaseId}`. The download URL must use HTTPS and the approved `https://positron-portal.com/dkr-r/downloads/` path, redirects are refused, downloaded byte length and SHA-256 must match the server proof, and file magic is checked before install.
- Installable current formats: `.zip` (passed to the existing native pack/texture/track importer), `.dkrmap` (passed to the current track validator), `.xdelta` (Legacy ROM-copy patch). `.bps`, `.ips`, `.rtz`, `.nrm`, `.dkrcode`, and `.7z` are shown with an explicit unsupported-format explanation; no fake success is reported.

## XDelta / Legacy
- `cmake/gb_legacy_delta.cmake` builds xdelta3 v3.2.0 from a pinned revision and checks every upstream source SHA-256; XZ/liblzma is pinned to v5.8.1 by archive SHA-256. The DeltaPatcher GUI/wxWidgets project is not pulled into the game.
- The Android JNI wrapper supports both `arm64-v8a` and `armeabi-v7a`, applies an XDelta patch in memory into an atomic temporary file, checks the VCDIFF magic and validates the output ROM's revision/layout before committing it. XZ's secondary LZMA dictionary request is bounded at 64 MiB.
- Legacy requires the clean US 1.1 (us.v80) 12 MiB image whose SHA-256 is `7de1a8fb2a9558cfc3d9ad4497df698c1e89cf7095ac1531557df2af40ba8bcf`. EU 1.1 and US 1.0 are deliberately refused as XDelta bases for this runtime.
- `game.rom` is never overwritten. Patch payload, prepared ROM copy and active marker live under the private `files/legacy-mods/` tree. `GameActivity` selects the modified output only after its base hash and stored output hash are re-verified. Only then does JNI set `MDKR_ROM_ALLOW_MODIFIED=1` for the native engine, which still checks the recognized US 1.1 identity and asset table.
- Repeated install IDs are rejected until the prior Legacy entry is removed, so a failed update cannot overwrite a working installation. Removal rolls the moves back and reactivates the prior selection if any backup step fails.
- A ZIP can be used as a Legacy container only when it contains exactly one `.xdelta` patch. Multi-patch chains are rejected rather than guessed. Deleting Legacy content moves its files to a private backup directory; removing the active patch resets selection to the original ROM.
- Since GoldenBalloon is a decompilation/recompilation port, XDelta changes to original MIPS program code are not automatically translated into changes to the already-compiled C game logic. Such ROM hacks may prepare successfully but not reproduce code-only behavior. This UI does not claim to import DKR-R-specific character/track runtime systems wholesale.

## Store format boundaries
- Browsing all public catalogue categories is supported. Installation is enabled only for formats this build can actually route to a current importer.
- RT64 texture packs, DKR-R native resource/character/audio packages and `rt64.json` are not applied by GoldenBalloon's Rice/GLideN64 resource layer; the screen reports the format limitation rather than marking them installed.
- The catalogue describes creator-provided requirements. For Legacy patches, the US 1.1 base requirement is additionally imposed locally and cannot be overridden by catalogue text.

## Build
Requires the project's existing SDK/NDK setup plus an internet connection at CMake configure time to fetch the hash-pinned xdelta3/XZ sources:

```bash
GB_ANDROID_ABIS=arm64-v8a,armeabi-v7a GB_VERSION_CODE=40713 ./tools/android/build_v47.sh
```

The visible version remains `V4.7`, package ID remains `org.goldenballoon.mobile`, and current versionCode is `40713`. Signing still requires the original authorized key. Android SDK/NDK and real-device startup/gameplay tests must be run in the user's build environment; this package is source code and does not claim a completed APK build in an environment without the Android SDK.

## Tests

```bash
python3 -m pytest -q tests/test_v47_patch_40713_store_legacy.py
python3 -m pytest -q tests
```

Test the Store with a network connection, an official package with valid integrity metadata, a deliberately changed download, a malformed XDelta, the wrong region ROM, a valid US 1.1 ROM + known asset-only patch, play/deactivate/remove/recovery, and both `arm64-v8a` and `armeabi-v7a` device/emulator targets.
