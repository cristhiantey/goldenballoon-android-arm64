#!/usr/bin/env python3
"""Static regression contracts for V4.7 patch 40707 rocket lifecycle; device validation is still required."""
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]
def read(path): return (ROOT / path).read_text(encoding="utf-8")
rocket = read("game/src/vehicle_rocket.c")
objects = read("game/src/objects.c")
notes = read("V4_7_PATCH_40707_NOTES.md")
packager = read("tools/android/package_sdk.py")
build = read("tools/android/build_v47.sh")
# No physics-phase boost mesh emission; physics/water routing stays native.
rocket_physics = rocket.split("enum RocketAnimations", 1)[0]
assert "func_8000B750(obj, boostIndex, VEHICLE_ROCKET, boostFxType, 1)" not in rocket_physics
assert "func_80046524(updateRate, updateRateF, obj, racer)" in rocket_physics
# The FX pass owns the Rocket exhaust, after the buffer flip/reset, with a fixed rocket nozzle anchor.
fx = objects.split("void racerfx_update(s32 updateRate)", 1)[1].split("Object *racerfx_get_boost", 1)[0]
assert fx.index("gNumOfBoostVerts = 0;") < fx.index("func_8000B750(racerObject, racer->racerIndex")
assert "VEHICLE_ROCKET, rocketBoostType, 0" in fx
assert "gRaceStartTimer == 100" in fx and "speed < 0.5f" in fx
assert "rocketBoostType = BOOST_LARGE_FAST" in fx and "rocketBoostType = BOOST_MEDIUM_FAST" in fx
# Transient incomplete racer/asset state and finite geometry buffers are guarded.
assert "asset20 == NULL" in fx and "gRacers != NULL && i < gNumRacers" in fx
assert "racerObject == NULL || racerObject->racer == NULL" in fx
assert "racer->racerIndex < 0 || racer->racerIndex >= NUMBER_OF_CHARACTERS" in fx
assert "gNumOfBoostVerts <= gBoostVertCount - BOOST_VERT_COUNT" in objects
assert "gNumOfBoostTris <= gBoostTriCount - BOOST_TRI_COUNT" in objects
render = objects.split("void func_800135B8(Object *boostObj)", 1)[1].split("/**", 1)[0]
assert "owner == NULL" in render and "asset == NULL" in render
assert "vertexIndex <= gBoostVertCount - BOOST_VERT_COUNT" in render
assert "triangleIndex <= gBoostTriCount - BOOST_TRI_COUNT" in render
# Selector cleanup and update-safe package version remain intact.
menu = read("game/src/menu.c")
free = menu.split("void charselect_free(void)", 1)[1].split("/**", 1)[0]
assert free.index("wizpig_visual_select_end()") < free.index("menu_assetgroup_free(gCharSelectObjectIndices)")
assert "org.goldenballoon.mobile" in packager
assert "GB_VERSION_CODE:-40736" in build and "GB_VERSION_CODE <= 40735" in build
assert "GB_VERSION_CODE','40900'" in packager and "GB_VERSION_NAME','V4.9'" in packager
assert "versionCode=40707" in notes and "versionName=V4.7" in notes
print("PASS: V4.7 patch 40707 historical Rocket FX lifecycle; active metadata 40715, buffer bounds, selector lifetime, and Android metadata contracts")
