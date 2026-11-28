"""PATCH24 contracts for the US 1.0 ROM path and explicit Legacy mod bases."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def read(path):
    return (ROOT / path).read_text(encoding="utf-8")


def test_us10_identity_integrity_and_language_table_guard():
    rom_id = read("platform/rom_id.c")
    validation = read("platform/rom_validation.c")
    text = read("game/src/game_text.c")
    cmake = read("CMakeLists.txt")
    assert '"us.v77",  \'E\', 0x0, 0x53D440E7, 0x7519B011' in rom_id
    assert '0x0ECB60, 0x0ECC30, 0xAC9630, 1' in rom_id
    assert '0cb115d8716dbbc2922fda38e533b9fe63bb9670' in validation
    assert 'mdkr_sha1_hex(data, size, out->sha1)' in validation
    assert 'DKR_ROM_VALIDATION_HASH_MISMATCH' in validation
    assert 'textID = requestedTextID' in text and 'language = LANGUAGE_ENGLISH' in text
    start = text.index('s32 requestedTextID = textID;')
    end = text.index('asset_load(ASSET_GAME_TEXT_TABLE', start) + 120
    lookup = text[start:end]
    assert lookup.index('if (textID < 0 || textID >= gTextTableEntries)') < lookup.index('asset_load(ASSET_GAME_TEXT_TABLE')
    assert 'platform/sha1.c' in cmake


def test_legacy_packages_pin_base_revision_and_validate_every_chain_step():
    manager = read("android/app/src/main/java/org/goldenballoon/mobile/LegacyModManager.java")
    jni = read("platform/android/legacy_delta_jni.c")
    java_bridge = read("android/app/src/main/java/org/goldenballoon/mobile/LegacyDelta.java")
    assert 'if(spec==null)return new BaseSpec(detectedBuild)' in manager
    assert 'rom-base.json' in manager and 'j.optInt("schema",0)!=1' in manager
    assert 'baseRomBuild' in manager and 'baseRomSha1' in manager and 'baseRomSha256' in manager
    assert 'REQUIRED_US10_SHA1.equalsIgnoreCase(j.optString("baseRomSha1",""))' in manager
    assert 'REQUIRED_US11_SHA256.equalsIgnoreCase(j.optString("baseRomSha256",""))' in manager
    assert 'i>0,expectedBuild' in manager
    assert 'strcmp(expected_build, "us.v77") != 0' in jni
    assert 'strcmp(source_info.id.decompBuild, expected_build) != 0' in jni
    assert 'strcmp(output_info.id.decompBuild, expected_build) != 0' in jni
    assert 'dkr_rom_validate_image_for_build(output' in jni
    assert 'String expectedBuild' in java_bridge


def test_user_facing_revision_messages_and_online_scope_are_honest():
    launcher = read("android/app/src/main/java/org/goldenballoon/mobile/LauncherActivity.java")
    settings = read("android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java")
    native_match = read("platform/android/android_native_match.c")
    history = read("PATCH_HISTORY.md")
    assert 'PATCH29 · ROM US 1.0 · XDELTA POR BASE · MOTORES US 1.0/1.1' in launcher
    assert 'US 1.0 (NTSC-U Rev 0)' in launcher and 'rom-base.json' in launcher
    assert 'Los .xdelta sueltos y los ZIP sin rom-base.json usan la revisión de la ROM limpia importada' in settings
    assert 'String baseLabel=LegacyModManager.BUILD_US10.equals(mod.baseBuild)?"Diddy Kong Racing US 1.0 (us.v77)":"Diddy Kong Racing US 1.1 (us.v80)"' in settings
    assert 'MOD COMPATIBLE · base ' in settings and 'us.v77' in settings and 'us.v80' in settings
    assert 'strncmp(fp,"us.v80:",7)!=0 && strncmp(fp,"pal.v80:",8)!=0' in native_match
    assert '40724 · PATCH24' in history
