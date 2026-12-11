"""PATCH25 source contracts: genuinely distinct v77/v80 engines and truthful ROM indicator."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def read(path):
    return (ROOT / path).read_text(encoding="utf-8")


def test_android_builds_a_real_v77_game_code_profile_not_only_a_new_asset_lut():
    cmake = read("CMakeLists.txt")
    assert "add_library(mdkr64_us10 SHARED)" in cmake
    assert "OUTPUT_NAME main_us10" in cmake
    assert "list(REMOVE_ITEM _gb_us10_defs VERSION_us_v80)" in cmake
    assert "target_compile_definitions(mdkr64_us10 PRIVATE VERSION_us_v77)" in cmake
    assert "VERSION_us_v80" in cmake and "VERSION_us_v77" in cmake
    assert "target_sources(mdkr64_us10 PRIVATE ${_gb_us10_sources})" in cmake


def test_apk_build_and_verifier_include_both_engine_profiles_for_each_abi():
    package = read("tools/android/package_sdk.py")
    wrapper = read("tools/android/build_v47.sh")
    verify = read("tools/android/verify_apk.py")
    assert "--target','mdkr64','mdkr64_us10'" in package
    assert "native/'libmain.so'" in package and "native/'libmain_us10.so'" in package
    assert "('libmain.so','libmain_us10.so','libSDL2.so','libc++_shared.so')" in verify
    assert "GB_VERSION_CODE:-40736" in wrapper
    assert "GB_VERSION_CODE','40900'" in package
    assert "GB_VERSION_NAME','V4.9'" in package


def test_validated_native_build_identity_reaches_launcher_without_guessing():
    bridge = read("platform/android/android_bridge.c")
    probe = read("android/app/src/main/java/org/goldenballoon/mobile/DeviceProbe.java")
    launcher = read("android/app/src/main/java/org/goldenballoon/mobile/LauncherActivity.java")
    assert "Java_org_goldenballoon_mobile_LauncherActivity_nativeRomBuild" in bridge
    assert "dkr_rom_validate_image(bytes, (uint32_t)n, \"ROM\", NULL, &result)" in bridge
    assert 'LauncherActivity.nativeRomBuild(input.getString("rom"))' in probe
    assert 'result.putString("romBuild",romBuild)' in probe
    assert "showRomStatus(verifiedBuild)" in launcher and "RomBuildInfo.indicator(build)" in launcher
    assert "RomBuildInfo.engineLabel(romBuild)" in launcher


def test_game_loads_the_engine_matching_clean_rom_or_verified_legacy_base():
    game = read("android/app/src/main/java/org/goldenballoon/mobile/GameActivity.java")
    manager = read("android/app/src/main/java/org/goldenballoon/mobile/LegacyModManager.java")
    info = read("android/app/src/main/java/org/goldenballoon/mobile/RomBuildInfo.java")
    assert "LegacyModManager.selectedRomBuild(this)" in game
    assert "RomBuildInfo.engineLibrary(selectedRomBuild)" in game
    assert 'return new String[]{"c++_shared", "SDL2", selectedEngineLibrary};' in game
    native_room = read("android/app/src/main/java/org/goldenballoon/mobile/NativeRoom.java")
    assert 'System.loadLibrary(activity.selectedNativeEngineLibrary())' in native_room
    assert 'System.loadLibrary("main")' not in native_room
    assert "static String selectedRomBuild(Context context)" in manager
    assert 'String build = new JSONObject(readSmall(marker)).optString("baseRomBuild", "")' in manager
    assert '"584d59412b3a8c675f5569516a0406128028929e31544490a4dbc3ab16a038b9".equalsIgnoreCase(sha256)' in manager
    assert 'return US10.equals(build) ? "main_us10" : "main";' in info
    assert 'if (US10.equals(build)) return "Motor US 1.0 (VERSION_us_v77)";' in info


def test_launcher_and_boot_badge_only_label_verified_build_ids():
    info = read("android/app/src/main/java/org/goldenballoon/mobile/RomBuildInfo.java")
    game = read("android/app/src/main/java/org/goldenballoon/mobile/GameActivity.java")
    launcher = read("android/app/src/main/java/org/goldenballoon/mobile/LauncherActivity.java")
    assert 'return "ROM/base: revisión no verificada\\n" +' in info
    assert 'Mods: compatibilidad no confirmada' in info
    assert 'ROM COMPATIBLE · US 1.0 verificada' in info
    assert 'ROM COMPATIBLE · US 1.1 verificada' in info
    assert "romVersionBadge=new TextView(this)" in game
    assert "romVersionBadge.setText(RomBuildInfo.indicator(selectedRomBuild))" in game
    assert "romVersionBadge=MobileUi.text(this,RomBuildInfo.indicator(selectedRomBuild),11)" not in game
    assert 'PATCH29 · ROM US 1.0 · XDELTA POR BASE · MOTORES US 1.0/1.1' in launcher


def test_native_session_logs_actual_compile_profile_and_detected_rom_separately():
    rom_io = read("platform/rom_io.c")
    assert "Compiled game-code profile: US 1.0 (VERSION_us_v77)" in rom_io
    assert "Compiled game-code profile: v80 (VERSION_us_v80; US 1.1/EU 1.1 asset profile)" in rom_io
    assert "Validated ROM revision: %s (%s)" in rom_io


def test_official_reference_and_unsupported_revisions_remain_strict():
    rom_id = read("platform/rom_id.c")
    validation = read("platform/rom_validation.c")
    assert '"us.v77",  \'E\', 0x0, 0x53D440E7, 0x7519B011' in rom_id
    assert '"pal.v77"' in rom_id and '"jpn.v79"' in rom_id
    assert "DKR_ROM_VALIDATION_HASH_MISMATCH" in validation
    assert "int dkr_rom_validate_image(uint8_t *data, uint32_t size" in validation
