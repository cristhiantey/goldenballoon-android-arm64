# Golden Balloon Android V4.0 — Ultimate Netcode / UX revision

Base: V4.0 native Online built on the user's V3.2 local-multiplayer architecture.

## Online performance
- Internet never waits inside the renderer/simulation drain.
- Local Wi-Fi/Bluetooth keeps the original V3.2 lockstep path unchanged.
- Online uses repeat-last prediction + dirty-tick rollback/correction.
- Adaptive WAN input lookahead: 4–8 ticks depending on measured server ping.
- Input traffic is batched (up to 12 numbered ticks per relay packet).
- Network worker wakes independently of render (~125 Hz while racing).
- TCP_NODELAY remains enabled for the small AemuPostoffice control/relay sockets.
- Render/FPS limit remains a per-device graphics setting; WAN latency affects input delay/corrections instead of deliberately pacing FPS.

## Online lobby and bots
- Human-control architecture remains safely capped at 4 simultaneous humans.
- Lobby can represent up to 6 participants/field slots.
- When at least 2 humans are present, host can add/remove bots until total racers reaches 6.
- Bot controls disappear when the field is full.

## Player names
- During native track selection, Z opens a small top-right native overlay.
- `NOMBRES: SI/NO` is synchronized through room state.
- During the race each device hides its own name and renders the other online names with the game's native font.

## Updates
- The in-game Update tab checks/downloads directly inside the same settings screen.
- Launcher keeps its external Update screen as well.
- Detection uses GitHub release identity in addition to version parsing, so a newly published release is detected even when the visible 0.4.0 line is retained with a suffix.
- APK is validated for package name, signature, architecture, min SDK, size and SHA-256 when GitHub provides a digest.
- Every published APK still MUST use the same signing key and a strictly greater Android versionCode. Android itself enforces both requirements.
- Build supports `GB_VERSION_CODE`, `GB_VERSION_NAME` and release signing environment variables.

## Touch controls
- Physical controller and touch controller settings are separated.
- New `Personalización de controles` disclosure.
- Per-control size: 45–225%.
- Per-control opacity: 10–100%.
- New HUD profile from scratch, position editor, reset, import/export.
- HUD profile format `goldenballoon-hud` V2; imports V2/V1 JSON and legacy `.hud` layouts.

## Quick Save / Save Data
- New `Guardado rápido` tab.
- Optional background monitoring every 15/30/60/120/300 seconds.
- A checkpoint is copied only after changed Save Data remains stable across consecutive scans.
- Manual checkpoint and restore latest.
- Safe Save Data ZIP export/import with traversal and size protections.
- This feature snapshots persistent Save Data/progress; it is NOT an emulator-style mid-frame RAM save-state.

## Protocol compatibility
- Online game code: `GBV400004`.
- Wire protocol: 4.
- All phones in one room should use this same revision.

## Verification in this workspace
- strict C compile of `v4_online_client.c`: PASS (`-Wall -Wextra -Werror`).
- AemuPostoffice control + PDP relay smoke test: PASS.
- native Online flow integration test: PASS.
- ReleasePolicy JVM smoke test: PASS.
- Java brace/syntax sanity: PASS.

A full Android APK build still requires Java 17 + Android SDK/NDK 28.2.13676358 and the Android build tools.
