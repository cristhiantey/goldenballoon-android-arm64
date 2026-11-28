"""Regression contracts for V4.7 patch 40708; Android device playtest is still required."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
def read(path):
    return (ROOT / path).read_text(encoding="utf-8")

visual = read("game/src/wizpig_visual.c")
objects = read("game/src/objects.c")
manager = read("android/app/src/main/java/org/goldenballoon/mobile/ContentPackManager.java")
launcher = read("android/app/src/main/java/org/goldenballoon/mobile/LauncherActivity.java")
settings = read("android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java")
notes = read("V4_7_PATCH_40708_NOTES.md")
build = read("tools/android/build_v47.sh")
packager = read("tools/android/package_sdk.py")

# Rocket model composition does not pin a full-mesh form to one dump's exact counts.
rocket_schema = visual[visual.index("if (objectID != ASSET_OBJECT_ID_WIZPIGROCKET)"):visual.index("static s32 wizpig_donor_model_schema_ready")]
assert "numberOfVertices > 0" in rocket_schema and "numberOfBatches <= 128" in rocket_schema
assert "numberOfVertices == 887" not in rocket_schema
# The rider must not inherit the vehicle's hidden flag, and composition retries must not stop forever.
assert "rider->trans.flags &= ~OBJ_FLAGS_INVISIBLE" in visual
assert "slot->attempts = 0" in visual and "WIZPIG_VISUAL_RETRY_LIMIT" in visual
# Rocket/running/plane replacement doesn't need the car/hover donor geometry fingerprint.
assert "sWizpigForm == WIZPIG_VISUAL_FORM_CLASSIC" in visual
assert "!wizpig_donor_schema_ready(owner)" in visual
# Both mesh and sprite are scaled by velocity; max speed selects the original native final FAST tier.
assert "wizpig_rocket_effect_scale(speed)" in objects
assert "objTransform.trans.scale *= wizpig_rocket_effect_scale(speed)" in objects
assert "speed >= 18.0f" in objects and "rocketBoostType = BOOST_LARGE_FAST" in objects
assert "return 0.12f + (1.0f - 0.12f) * t" in objects
# Launcher import handles native ZIPs; xdelta is clearly rejected instead of misinstalled.
assert "PICK_CONTENT_PACK" not in launcher and "IMPORTAR MOD / TEXTURAS ZIP" not in launcher
assert 'MobileUi.button(modsHeader,"＋  Importar mod / paquete ZIP",game::importContentPack)' in settings
assert "normalizeWrappedNativePack" in manager and "ZipInputStream" in manager
assert "MIN_REMAINING_STORAGE_BYTES" in manager and "safeEntryName" in manager
assert 'lower.endsWith(".xdelta")' in manager and "necesita la ROM base exacta" in manager
assert "pack.ini" in settings and "normalizeWrappedNativePack" in manager
# The visible release identity remains V4.7 with increased maintenance code.
assert 'GB_VERSION_CODE:-40736' in build and 'GB_VERSION_CODE <= 40735' in build
assert "GB_VERSION_CODE','40800'" in packager and "GB_VERSION_NAME','V4.8'" in packager
assert "`versionCode` es `40708`" in notes and "versionName=V4.7" in notes
print("PASS: 40708 Wizpig rocket visibility, adaptive FX scaling, retry recovery, and safe launcher pack normalization contracts")
