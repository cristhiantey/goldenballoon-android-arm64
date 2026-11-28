# Golden Balloon V4.7.1 — PATCH20 (versionCode 40720)

PATCH20 is an incremental maintenance update based on the supplied PATCH19 source. It keeps the visible application version `V4.7.1`, application ID `org.goldenballoon.mobile`, and external authorized signing process. It is a source patch; an APK is not considered built or tested unless the Android SDK/NDK and native dependencies are available and the build succeeds.

## Corrections

- **Native quick-match input routing:** consume the title-menu controller/touch buttons and sticks after the native multiplayer overlay processes them, preventing player-count selection from leaking into the retail/default options menu in the same frame.
- **Native multiplayer lobby:** use the existing `SEQUENCE_MAIN_LOBBY_AREA` music rather than restarting the standard title/menu track. The lobby still uses existing in-game assets; no race-track music was added.
- **Rocket Wizpig audio:** stop restarting the normal racer-selection theme on every form change. The rocket challenge sequence is allowed to continue while navigating the selector; normal destination/menu music is restored by the regular menu transition.
- **Rocket Wizpig visibility and scale:** disable the player-one-only proximity fade on the controlled rocket-form replacement, keep it fully visible through overtakes, and use a separate medium scale (`0.275`) for the rocket form. Classic plane/vehicle and running forms keep their separate scale constants.
- **Character-select viewports:** reset stale race split viewport/scissor values before the local or online selector opens.
- **Immediate bonus-racer roster:** when a currently open selector detects that the Wizpig/Terry bonus roster gate changed, it safely frees and reinitializes the character-select menu at an engine-owned frame boundary so the roster can update without restarting the whole game.
- **Settings UI:** add quick tabs for image, render resolution, FPS/interpolation and advanced graphics. The Apply / Apply and Back footer is visible only when native settings differ from the snapshot taken on opening the page. Added actions to discard unsaved edits and restore known native settings defaults without deleting save data, progress, ROMs, or installed content.
- **Launcher:** move the quick-start checkbox to the launcher, remove the direct “Import mod / textures ZIP” shortcut (the in-game Mods and Textures page retains its import actions), skip the logo wait only, and preserve the native title-theme music.
- **Removed stale messaging:** no user-facing “private rooms removed/disabled” notice or toast remains in the Android multiplayer settings flow. Legacy callbacks from old menu action IDs are ignored silently; no room code is fabricated.
- **Release identity:** default Android `versionCode` advances to `40720`; the visible version remains `V4.7.1`.

## PATCH20 source-compile correction (same patch)

- Fixed `GameSettings.java` in `scrollToSettingsGroup`: `getParent()` returns `ViewParent`, so assigning it directly to `View` caused `incompatible types: ViewParent cannot be converted to View` under Java compilation. The code now stores the result as `ViewParent`, checks it with `instanceof ScrollView`, safely casts it, and posts the smooth scroll through the verified `ScrollView`. It also guards a missing page/target.
- Added a source-contract regression test so the invalid assignment does not return. This is a correction within PATCH20; the package identity and version code remain unchanged (`40720`).

## Validation boundary

Source-contract tests and server tests are recorded in `GoldenBalloon-PATCH20-TEST-RESULTS.txt`. Static/source tests cannot prove audio mix quality, touch/controller routing on every device, model visibility in a physical race, or successful online gameplay across NAT/CGNAT. These need Android devices and two independent networks. The patch does not claim private-room or public-relay end-to-end verification.
