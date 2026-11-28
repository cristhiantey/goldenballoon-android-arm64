from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def read(path):
    return (ROOT / path).read_text(encoding="utf-8")


def test_clean_base_remains_strict_but_managed_mods_can_be_variable_size():
    validation = read("platform/rom_validation.c")
    header = read("platform/rom_validation.h")
    manager = read("android/app/src/main/java/org/goldenballoon/mobile/LegacyModManager.java")
    assert "size != DKR_ROM_SIZE_BYTES" in validation
    assert "policy->allowModified" in validation
    assert "DKR_ROM_MAX_SIZE_BYTES  0x04000000u" in header
    assert "isRuntimeRomSize(next.length(),expectedBuild)" in manager
    assert "MIN_US10_ROM_BYTES=0x00AC9630L" in manager
    assert "MIN_US11_ROM_BYTES=0x00B8CFD0L" in manager


def test_runtime_uses_the_validated_lut_end_not_only_the_vanilla_linker_end():
    rom_id = read("platform/rom_id.h")
    validation = read("platform/rom_validation.c")
    rom_io = read("platform/rom_io.c")
    profile = read("platform/modern_character_gameplay_profile.c")
    assert "validatedRomEnd" in rom_id
    assert "id->validatedRomEnd = candidate.validatedEnd" in validation
    assert "gDkrRomEnd = id->validatedRomEnd" in rom_io
    assert "id->validatedRomEnd != 0u ? id->validatedRomEnd : id->romEnd" in profile


def test_xdelta_decoder_grows_output_and_revalidates_the_full_rom_image():
    jni = read("platform/android/legacy_delta_jni.c")
    assert "GB_LEGACY_MAX_OUTPUT DKR_ROM_MAX_SIZE_BYTES" in jni
    assert "output_capacity = DKR_ROM_SIZE_BYTES" in jni
    assert "result != ENOSPC" in jni and "output_capacity *= 2u" in jni
    assert "written != DKR_ROM_SIZE_BYTES" not in jni
    assert "dkr_rom_validate_image_for_build(output" in jni
    assert "strcmp(output_info.id.decompBuild, expected_build)" in jni


def test_managed_mod_is_selected_for_game_boot_and_original_rom_stays_clean():
    game_activity = read("android/app/src/main/java/org/goldenballoon/mobile/GameActivity.java")
    manager = read("android/app/src/main/java/org/goldenballoon/mobile/LegacyModManager.java")
    assert "File patchedRom = LegacyModManager.activeRom(this)" in game_activity
    assert "nativeSetModifiedRomAllowed(patchedRom != null)" in game_activity
    assert "patchedRom != null ? patchedRom" in game_activity
    assert "prepared.output.length()" in game_activity
    assert "MOD COMPATIBLE" in game_activity and "salida " in game_activity
    assert "new File(context.getFilesDir(),\"game.rom\")" in manager
    assert "ROM original no se modificará" in manager
    assert "digestNormalizedRom(f,\"SHA-256\")" in manager
    assert "byte[] buffer=new byte[64*1024]" in manager
    assert "normalizedRomBytes" not in manager


def test_multiplayer_fingerprint_can_identify_variable_size_managed_dkr_roms():
    native_match = read("platform/android/android_native_match.c")
    assert "DKR_ROM_MAX_SIZE_BYTES" in native_match
    assert "DkrRomValidationOptions managed_mod = {0, 1}" in native_match
    assert "dkr_rom_validate_image(rom, (uint32_t)size, path" in native_match


def test_track_map_is_not_mislabeled_as_playable_until_runtime_adapter_exists():
    settings = read("android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java")
    assert "no se presentan como jugables" in settings
    assert "adaptador de runtime" in settings
