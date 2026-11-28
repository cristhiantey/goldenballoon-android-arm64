# Golden Balloon V4.7.1 — PATCH21 Java compile hotfix

## Error addressed

The PATCH21 source called `buildLegacyPanel(legacyPanel)` from `GameSettings.java` but the corresponding method declaration had been dropped while the integrated mod-store page was removed. The Java compiler therefore reported `GameSettings.java:701: cannot find symbol` before the native build started.

## Fix

Restored the `private void buildLegacyPanel(LinearLayout panel)` helper in `android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java`. It reinstates only the Legacy/ROM-hacks settings panel and its local import/deactivate actions; it does not restore the integrated mod store.

No package ID, visible app version, versionCode, native code, or signing setup was changed. This is a source hotfix for the existing V4.7.1 PATCH21 line, not a new Android release artifact.

## Validation

- `python3 -m pytest -q tests --maxfail=1`: 55 passed.
- `tests/android/JavaSyntaxCheck.java` parsed all Java files in `android/app/src/main/java/org/goldenballoon/mobile`: PASS.
- Contract guard verifies the `buildLegacyPanel(legacyPanel)` call has one matching method declaration and that the Legacy panel's referenced members remain present: PASS.
- Full Android compile remains unverified in this environment because Android SDK/NDK (`android.jar`) are not installed. The specific missing method symbol is now defined; this report does not claim an APK build was performed.
