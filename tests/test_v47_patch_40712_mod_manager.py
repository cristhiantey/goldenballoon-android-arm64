from pathlib import Path
import shutil
import subprocess

ROOT = Path(__file__).resolve().parents[1]

def read(rel):
    return (ROOT / rel).read_text(encoding="utf-8")

manager = read("android/app/src/main/java/org/goldenballoon/mobile/ContentPackManager.java")
settings = read("android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java")
activity = read("android/app/src/main/java/org/goldenballoon/mobile/GameActivity.java")
manifest_h = read("platform/mod_manifest.h")
manifest_c = read("platform/mod_manifest.c")
registry_h = read("platform/mod_registry.h")
registry_c = read("platform/mod_registry.c")
native_platform = read("platform/platform_sdl_min.c")
build = read("tools/android/build_v47.sh")
packager = read("tools/android/package_sdk.py")
notes = read("V4_7_PATCH_40712_MOD_MANAGER_NOTES.md")

def test_patch_metadata_and_abis():
    assert "GB_VERSION_CODE:-40736" in build
    assert "GB_VERSION_CODE <= 40735" in build
    assert "GB_VERSION_CODE','40800'" in packager
    assert "GB_VERSION_NAME','V4.8'" in packager
    assert "arm64-v8a,armeabi-v7a" in build
    assert "org.goldenballoon.mobile" in activity


def test_in_game_layer_manager_uses_native_settings_and_restart():
    assert 'contentSection(page,"Gestor de mods",R.drawable.ic_tab_mods)' in settings
    assert '"Activar"' in settings and '"Desactivar"' in settings
    assert 'GameActivity.nativeApply(new String[]{"Content.PackDisabled"}' in settings
    assert 'game.restartAfterContentSettingsApplied()' in settings
    assert '.gb-backups' in settings and 'restoreLatestRemovedPack' in settings
    assert 'updateContentImportProgress' in settings and 'ProgressBar' in settings
    assert 'ContentPackManager.importZip(this,uri,(stage,current,total)' in activity
    assert 'Integridad local: SHA-256 verificado' in settings
    assert 'scheduleContentPackRestart();' in activity


def test_zip_integrity_progress_metadata_and_content_detection():
    assert 'verifyArchiveEntryCrcs' in manager and 'CRC32' in manager
    assert 'verifyOrRecordInstalledFingerprint' in manager and 'recordInstalledFingerprint' in manager
    assert 'writeFingerprintReceipt' in manager and 'huella SHA-256 no coincide' in manager
    assert 'rutas duplicadas o ambiguas' in manager and 'más de un pack.ini' in manager
    assert 'MessageDigest.getInstance("SHA-256")' in manager
    assert 'ProgressListener' in manager and 'reportProgress' in manager
    assert 'requires' in manager and 'conflicts' in manager
    assert 'isModelResource' in manager and 'isAudioResource' in manager
    assert 'nativeMusicCount' in manager and 'characterCount' in manager
    assert 'No fixed cap on the compressed ZIP' in manager
    assert 'MAX_ARCHIVE_ENTRIES = 100000' in manager


def test_native_dependencies_are_fail_closed_and_preserve_overlay_order():
    assert 'MDKR_MOD_RELATIONS_MAX' in manifest_h
    assert 'pack.requires' in manifest_c and 'pack.conflicts' in manifest_c
    assert 'mdkr_mod_registry_validate_relations' in registry_h
    assert 'duplicate pack name' in registry_c
    assert 'requires missing, ambiguous, or disabled pack' in registry_c
    assert 'conflicts with pack' in registry_c
    assert 'registry_sort(reg)' in registry_c
    assert 'mdkr_mod_registry_validate_relations(&s_contentPacks)' in native_platform
    assert 'Content.PackDisabled' in native_platform


def test_manifest_relation_parser_c_unit(tmp_path):
    compiler = shutil.which("cc") or shutil.which("gcc") or shutil.which("clang")
    if not compiler:
        return
    binary = tmp_path / "test_mod_manifest_relations"
    subprocess.run([
        compiler, "-std=c11", "-Wall", "-Wextra", "-Werror",
        "-I", str(ROOT / "platform"),
        str(ROOT / "tests/test_mod_manifest_relations.c"),
        str(ROOT / "platform/mod_manifest.c"),
        str(ROOT / "platform/config_ini.c"),
        "-o", str(binary),
    ], check=True)
    subprocess.run([str(binary)], check=True)

    # Exercise the real native relation validator too, not just string contracts.
    registry_binary = tmp_path / "test_mod_registry_relations"
    subprocess.run([
        compiler, "-std=c11", "-Wall", "-Wextra", "-Werror",
        "-ffunction-sections", "-fdata-sections", "-Wl,--gc-sections",
        "-I", str(ROOT / "platform"),
        str(ROOT / "tests/test_mod_registry_relations.c"),
        str(ROOT / "platform/mod_registry.c"),
        "-o", str(registry_binary),
    ], check=True)
    subprocess.run([str(registry_binary)], check=True)


def test_limits_and_xdelta_scope_are_disclosed():
    assert "ROM original no se modifica" in settings
    assert "nativeApplyXdelta" in read("android/app/src/main/java/org/goldenballoon/mobile/LegacyDelta.java")
    assert "GoldenBalloonXDelta" in read("cmake/gb_legacy_delta.cmake")
    assert "256 MiB" in notes and "100.000 entradas" in notes
