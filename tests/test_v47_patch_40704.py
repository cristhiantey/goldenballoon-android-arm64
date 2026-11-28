#!/usr/bin/env python3
"""Static contracts for V4.7 patch 40704; actual gameplay still needs a device build/test."""
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]
def read(p): return (ROOT / p).read_text(encoding="utf-8")
packager=read("tools/android/package_sdk.py"); build=read("tools/android/build_v47.sh")
rocket=read("game/src/vehicle_rocket.c"); objects=read("game/src/objects.c")
racer=read("game/src/racer.c"); wizpig=read("game/src/wizpig_visual.c")
hud=read("android/app/src/main/java/org/goldenballoon/mobile/TouchControls.java")
activity=read("android/app/src/main/java/org/goldenballoon/mobile/GameActivity.java")
launcher=read("android/app/src/main/java/org/goldenballoon/mobile/LauncherActivity.java")
notes=read("V4_7_PATCH_40704_NOTES.md")
assert "versionCode=40704" in notes and "versionName=V4.7" in notes
assert "GB_VERSION_CODE','40800'" in packager and "GB_VERSION_NAME','V4.8'" in packager
assert 'GB_VERSION_CODE:-40736' in build and 'GB_VERSION_CODE <= 40735' in build
assert "(void) startTimer;" in rocket
assert "speed < 0.5f || gRaceStartTimer == 100" in objects
assert "rocketBoostType = BOOST_LARGE_FAST" in objects and "BOOST_MEDIUM_FAST" in objects
assert "racer->tappedR = 0" not in rocket.split("enum RocketAnimations", 1)[0]
assert "onWaterTrack" in rocket and "func_80046524(updateRate, updateRateF, obj, racer)" in rocket
assert "SEQUENCE_WIZPIGS_FIMAL_CHALLENGE" in wizpig and "SOUND_ROCKET_LAUNCH" in wizpig
assert "WIZPIG_VISUAL_FORM_ROCKET" in objects and "red = 64; green = 132; blue = 255" in objects
assert "savedTuneVehicle" in racer and "racer->waterTimer > 0" in racer
assert "MAX_CONTROLS = 16" in hud and 'root.optJSONArray("buttons")' in hud
assert '"hudControlCount"' in hud and '"actionMask"' in hud and '"goldenballoon-hud"' in hud
assert "hudEditBar" in activity and "adjustHudElement" in activity and "Opac." in activity
assert "PATCH29 · ROM US 1.0 · XDELTA POR BASE · MOTORES US 1.0/1.1" in launcher and "Cohete en tres fases" in launcher and "HUD ampliable" in launcher
print("PASS: historical 40704 behavior remains documented; active release metadata advances to V4.7.1 PATCH36 (code 40736).")
