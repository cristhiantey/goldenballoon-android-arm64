#!/usr/bin/env python3
"""Regression contracts for airborne rocket pickups and low-stutter pack reads."""
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]
def read(rel):
    return (ROOT / rel).read_text(encoding="utf-8")

objects = read("game/src/object_functions.c")
rocket = read("game/src/vehicle_rocket.c")
physics = read("game/src/taj_physics.h")
registry = read("platform/mod_registry.c")
registry_h = read("platform/mod_registry.h")
source = read("platform/mod_source.c")
build = read("tools/android/build_v47.sh")
packager = read("tools/android/package_sdk.py")
notes = read("V4_7_PATCH_40711_NOTES.md")

assert "static s32 obj_is_wizpig_rocket_form" in objects
assert "(racer->groundedWheels || rocketFlight)" in objects
assert "if (searchRadius < 70) searchRadius = 70" in objects
assert "racerRadius < 70) racerRadius = 70" in objects
assert "if (obj->interactObj->distance < 75)" in objects
assert "hitDist < 75" in objects
assert "interactObj->distance < 65" in objects
assert "obj_is_wizpig_rocket_form(racer) ? 65 : 45" in objects
assert "extern s32 gCurrentStickX" in rocket
assert "(savedStickX * 115) / 100" in rocket
assert "gCurrentStickX = savedStickX" in rocket
rocket_form = rocket.split("void update_rocket_form(", 1)[1].split("enum RocketAnimations", 1)[0]
assert "Do not clear zipperDirCorrection here" in rocket_form
assert "racer->zipperDirCorrection = FALSE" not in rocket_form
assert "zipperDirCorrection" in objects.split("void obj_loop_airzippers_waterzippers", 1)[1].split("void obj_init_groundzipper", 1)[0]
assert "TERRY_PHYSICS_PERFORMANCE_MULTIPLIER 1.05f" in physics
assert "MDKR_MOD_SOURCE_CACHE_SLOTS 4" in registry
assert "registry_source_cache_purge(reg)" in registry
assert "out->owns_source = 0" in registry
assert "if (file->owns_source)" in registry
assert "zip_last_path" in source and "zip_last_index" in source
assert "owns_source" in registry_h
assert "GB_VERSION_CODE:-40736" in build and "GB_VERSION_CODE <= 40735" in build
assert "os.environ.get('GB_VERSION_CODE','40900')" in packager
assert "int(version_code) <= 40899" in packager
assert "512 MiB" in notes and "1.05x" in notes and "sin medirlo en dispositivo real" in notes
print("PASS: PATCH11 rocket-only airborne pickups, bounded flight steering, Krunch-donor cruise tune and ZIP source LRU contracts")
