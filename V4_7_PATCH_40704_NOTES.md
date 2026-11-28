# Golden Balloon V4.7 — maintenance patch 40704

Visible app version remains **V4.7**. Android `versionCode` advances from `40703` to `40704` so Android can recognize this as a subsequent patch without labelling it V4.8. Package identity remains `org.goldenballoon.mobile`.

## Changes

- **Rocket effect restored to native size.** Removed the form-specific size reduction of the boost mesh. Brightness is now handled independently in the native renderer.
- **Three rocket FX states.** At rest (speed below 0.5) and during the pre-race start state (`startTimer == 100`), both the effect and illumination are disabled; at launch/low speed the stock-size effect uses subdued illumination; faster movement selects the game's FAST boost tiers and shifts toward the native blue palette. Power-up boost tiers remain authoritative while active.
- **Track-dependent vehicle physics.** The rocket runs through the native plane/flight solver on ordinary tracks and through the native hovercraft solver when a hovercraft is selected or the racer reaches a water surface. The effective vehicle identity is published for the remainder of that tick so collision and boost/pad handling can select plane or hovercraft rules.
- **R1 stunt input preserved.** The playable-form wrapper no longer clears the native double-tap flag before the flight solver sees it.
- **Selection preview cues.** Selecting rocket form plays the existing rocket-launch sound and briefly samples the final-boss sequence while the character selector remains active. The preview uses the existing Wizpig rocket asset with a restrained hover/tilt motion. On water, the rider/rocket adopts a mild bob/roll.
- **Wizpig locomotion timing.** The existing authored locomotion clip advances continuously instead of accumulating half-frames; speed and active boost raise the cadence. This does not fabricate an animation asset that is absent from the project.
- **Expandable HUD profile JSON.** Import/export now supports up to 16 controls with coordinates, names, scale/opacity, and an `actionMask` limited to button bits understood by the game engine. V1–V3 and the 22-coordinate legacy format remain importable. Arbitrary binary/unknown formats are not interpreted.
- **HUD editor quick actions.** The drag editor gains a compact top bar for selecting a control, adjusting size and opacity in-place, and saving. Existing layout/style preferences remain supported.
- **Release notes on launch.** A new icon-backed V4.7 patch card appears once for the new `versionCode` and describes the rocket, track, and HUD changes.

## Validation status

All five repository static regression scripts pass for the 40704 contracts. A native CMake configure was also attempted, but configuration stopped before compilation because the SDL2 development package is unavailable; the environment also does not expose Android SDK/NDK variables or a Gradle executable. No APK was compiled and the game was not tested on a physical device. C runtime collision/animation changes therefore still require gameplay verification. Source package only; no APK and no signing key are included.

## Update/signing

For direct installation over a published 4.6/4.7 APK, build the release with the **same original private signing key**. Keeping the package ID and visible version name does not make different signing keys compatible. Use `tools/android/build_v47.sh` with the original authorized release keystore and alias supplied via environment secrets. The source archive does not contain private signing material.

## Package metadata

```text
versionName=V4.7
versionCode=40704
applicationId=org.goldenballoon.mobile
```
