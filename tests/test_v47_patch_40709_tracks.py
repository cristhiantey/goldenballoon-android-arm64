#!/usr/bin/env python3
"""Static regression contracts for DKR-R track + paired Rice texture imports."""
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]
def read(rel): return (ROOT / rel).read_text()
manager = read("android/app/src/main/java/org/goldenballoon/mobile/ContentPackManager.java")
tracks = read("android/app/src/main/java/org/goldenballoon/mobile/DkrTrackPackManager.java")
settings = read("android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java")
activity = read("android/app/src/main/java/org/goldenballoon/mobile/GameActivity.java")
launcher = read("android/app/src/main/java/org/goldenballoon/mobile/LauncherActivity.java")
build = read("tools/android/build_v47.sh")
packager = read("tools/android/package_sdk.py")
notes = read("V4_7_PATCH_40709_NOTES.md")
assert "static final int KIND_TRACK = 4;" in manager
assert "DkrTrackPackManager.looksLikeTrackArchive(temporary)" in manager
assert "boolean dkrMapFile" in manager and 'endsWith(".dkrmap")' in manager
assert "(hasManifest ? KIND_MOD : 0) | (hasRiceTexture ? KIND_TEXTURE : 0)" in manager
assert '"custom-tracks"' in tracks and '.dkrmap/manifest.json' in tracks
assert '"textureDigest"' in tracks and '"sha256"' in tracks
assert "A track can be imported without its optional companion ZIP" in tracks
assert "MAX_TRACK_EXPANDED_BYTES" not in tracks and "ensureAvailableSpace" in tracks and "safeChild" in tracks
assert '"-hd-" + nonce + ".part.zip"' in tracks
assert "hdPackInstalled" in settings and 'Texturas' in settings and 'Pistas' in settings
assert "todavía no está disponible en la selección de carrera" in settings.lower()
assert "DkrTrackPackManager.isInstalledTrackDirectory(installed)" in activity
assert "DkrTrackPackManager.isInstalledTrackDirectory(installed)" not in launcher
assert "IMPORTAR MOD / TEXTURAS ZIP" not in launcher
assert "GB_VERSION_CODE:-40736" in build and "GB_VERSION_CODE <= 40735" in build
assert "'40800'" in packager and "'V4.8'" in packager
assert "`versionCode` to `40709`" in notes and "org.goldenballoon.mobile" in notes
assert "does **not** make" in notes.lower() and "track select" in notes.lower()
print("PASS: V4.7 patch 40709 tracks, linked HD texture validation, mixed-pack classification, safe catalog and honest runtime gating")
