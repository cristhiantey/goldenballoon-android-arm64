from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
def read(p): return (ROOT/p).read_text()
def test_version_contract_and_store_ui_removal():
    build=read('tools/android/build_v47.sh')
    pack=read('tools/android/package_sdk.py')
    ui=read('android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java')
    store=read('android/app/src/main/java/org/goldenballoon/mobile/ModStoreClient.java')
    assert 'GB_VERSION_CODE:-40736' in build and 'GB_VERSION_NAME:-V4.7.1' in build
    assert "os.environ.get('GB_VERSION_CODE','40800')" in pack
    assert "os.environ.get('GB_VERSION_NAME','V4.8')" in pack
    assert 'buildModStorePanel(' not in ui and 'refreshModStore()' not in ui
    assert 'Tienda de mods DKR-R' not in ui
    assert 'trustedDownloadUrl' in store and 'SHA-256 no coincide' in store

def test_xdelta_error_is_diagnostic_without_bypassing_validation():
    c=read('platform/android/legacy_delta_jni.c')
    assert 'output_capacity = DKR_ROM_SIZE_BYTES' in c and 'GB_LEGACY_MAX_OUTPUT DKR_ROM_MAX_SIZE_BYTES' in c
    assert 'result != ENOSPC' in c and 'output_capacity *= 2u' in c
    validation=read('platform/rom_validation.c')
    assert 'dkr_rom_validate_image_for_build(source' in c and 'dkr_rom_validate_image_for_build(output' in c
    assert 'dkr_rom_reference_sha256' in validation
    assert '7de1a8fb2a9558cfc3d9ad4497df698c1e89cf7095ac1531557df2af40ba8bcf' in validation
    assert '0cb115d8716dbbc2922fda38e533b9fe63bb9670' in validation
