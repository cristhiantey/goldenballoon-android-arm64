#!/usr/bin/env python3
"""Regression contracts for large ZIP imports and the improved Mods / Textures UI."""
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]
def read(rel): return (ROOT / rel).read_text(encoding="utf-8")
manager = read("android/app/src/main/java/org/goldenballoon/mobile/ContentPackManager.java")
tracks = read("android/app/src/main/java/org/goldenballoon/mobile/DkrTrackPackManager.java")
settings = read("android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java")
activity = read("android/app/src/main/java/org/goldenballoon/mobile/GameActivity.java")
launcher = read("android/app/src/main/java/org/goldenballoon/mobile/LauncherActivity.java")
build = read("tools/android/build_v47.sh")
packager = read("tools/android/package_sdk.py")
assert "MAX_ARCHIVE_BYTES" not in manager and "MAX_ARCHIVE_BYTES" not in tracks
assert "No existe un límite fijo de MiB" in manager and "copyWithSpaceGuard(input, output, root" in manager
assert "ensureAvailableSpace" in manager and "MIN_REMAINING_STORAGE_BYTES" in manager
assert "MAX_TRACK_EXPANDED_BYTES" not in tracks and "ensureAvailableSpace" in tracks
assert "static Inspection inspect(File file)" in manager
assert "compatibilitySummary()" in manager and "hasRt64Database" in manager
assert "PNG totales" in manager
notes = read("V4_7_PATCH_40710_NOTES.md")
assert "40710" in notes and "rt64.json" in notes and "192 MiB" in notes
assert "archivos auxiliares conservados" in manager
assert "rutas duplicadas o ambiguas tras normalizar" in manager
assert "hasRt64Database" in settings and "Reiniciar y aplicar cambios" in settings
assert '"Reiniciar"' in settings and '"Eliminar"' in settings
assert "contentExecutor.execute" in settings and "dismissed || generation!=contentRefreshGeneration" in settings
assert "GB-content-import" in activity and "game::restartForContentPacks" in settings
assert "restartAfterContentChange" in activity and "validateAndPlay()" in launcher
assert "GB_VERSION_CODE:-40736" in build and "GB_VERSION_CODE <= 40735" in build
assert "GB_VERSION_CODE','40800'" in packager and "GB_VERSION_NAME','V4.8'" in packager
print("PASS: V4.7 patch 40710 large archive streaming, dynamic free-space guard, compatibility report, action buttons and restart flow")
