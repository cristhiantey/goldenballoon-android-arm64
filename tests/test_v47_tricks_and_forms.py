#!/usr/bin/env python3
"""Static regressions for the V4.7 local trick transaction and boss forms."""
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]
bridge = (ROOT / "platform/android/android_bridge.c").read_text()
settings = (ROOT / "android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java").read_text()
activity = (ROOT / "android/app/src/main/java/org/goldenballoon/mobile/GameActivity.java").read_text()
wizpig = (ROOT / "game/src/wizpig_visual.c").read_text()
terry = (ROOT / "game/src/terry_visual.c").read_text()
racer = (ROOT / "game/src/racer.c").read_text()
rocket = (ROOT / "game/src/vehicle_rocket.c").read_text()
objects = (ROOT / "game/src/objects.c").read_text()
assert "pending_magic_state[29]" in bridge
assert "pthread_mutex_lock(&pending_magic_lock)" in bridge
assert "pending_magic_set" not in bridge and "pending_magic_clear" not in bridge
assert "pending_wizpig_form" in bridge and "pending_terry_form" in bridge
assert "nativeSetRacerForm" in activity and "nativeRacerFormsEnabled" in activity
assert "racerFormsEnabled" in settings and "Formas de jefes en selección · L1 / R1" in settings
assert all(label in settings for label in ("Personajes", "Poderes"))
assert "moveTabFromController" in settings and "dismissFromController" in settings
assert "L1" in settings and "R1" in settings
assert "R1 · Forma anterior" not in settings and "R2 · Forma siguiente" not in settings
menu = (ROOT / "game/src/menu.c").read_text()
assert "charselect_forms_allowed_for_player" in menu
assert "L_TRIG | R_TRIG" in menu and "< L1" in menu and "R1 >" in menu
assert "WIZPIG: COHETE ACTIVADO" in menu
assert "wizpig_visual_set_forms_enabled" in bridge
assert "pending_racer_forms_enabled" in bridge
assert "sSelect.slideOffset" in wizpig and "sSelect.slideOffset" in terry
assert "SOUND_VOICE_WIZPIG_HA" in racer and "SOUND_WHOOSH2" in racer
assert "func_8000B750(obj, boostIndex, VEHICLE_ROCKET, boostFxType, 1)" not in rocket
assert "func_8000B750(racerObject, racer->racerIndex" in objects and "VEHICLE_ROCKET, rocketBoostType, 0" in objects
assert "obj->interactObj == NULL" in rocket and "racer->racerIndex" in objects
assert "WIZPIG_VISUAL_FORM_ROCKET" in racer and "wizpig_visual_get_form()" in racer
assert "func_80046524(updateRate, updateRateF, obj, racer)" in rocket
assert "WIZPIG_VISUAL_FORM_RUNNING" in wizpig and "WIZPIG_ANIM_WALK" in wizpig  # retained only for legacy/internal compatibility
assert "WIZPIG: CORREDOR ACTIVADO" not in menu
assert "WIZPIG_VISUAL_FORM_ROCKET" in wizpig and "ASSET_OBJECT_ID_WIZPIGROCKET" in wizpig
assert "set_camera_shake_by_distance" in wizpig
assert "TERRY_VISUAL_FORM_FLIGHT" in terry and "TERRY_ANIM_FLY" in terry
assert "update_rocket_form" in racer and "update_rocket_form" in rocket
assert "Golden Balloon V4.8" in (ROOT / "tools/android/package_sdk.py").read_text()
print("V4.7 patch tricks/forms/controller contract: PASS")
