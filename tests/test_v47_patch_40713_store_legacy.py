#!/usr/bin/env python3
"""Contracts for the in-game DKR-R Store, modern layers, and guarded XDelta Legacy path."""
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]

def read(rel):
    return (ROOT / rel).read_text(encoding="utf-8")

settings = read("android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java")
store = read("android/app/src/main/java/org/goldenballoon/mobile/ModStoreClient.java")
legacy = read("android/app/src/main/java/org/goldenballoon/mobile/LegacyModManager.java")
activity = read("android/app/src/main/java/org/goldenballoon/mobile/GameActivity.java")
cmake = read("cmake/gb_legacy_delta.cmake")
jni = read("platform/android/legacy_delta_jni.c")
build = read("tools/android/build_v47.sh")
packager = read("tools/android/package_sdk.py")
notes = read("V4_7_PATCH_40713_MOD_STORE_LEGACY_NOTES.md")


def test_patch_40713_metadata_and_abis():
    assert 'GB_VERSION_CODE:-40736' in build
    assert 'GB_VERSION_CODE <= 40735' in build
    assert "os.environ.get('GB_VERSION_CODE','40800')" in packager
    assert 'org.goldenballoon.mobile' in activity
    assert 'arm64-v8a,armeabi-v7a' in build


def test_redesigned_mods_workspace_is_not_an_accordion():
    for label in ('Gestor de mods','Paquetes instalados','Texturas instaladas','Pistas personalizadas','Legacy · '):
        assert label in settings
    assert 'contentSection(' in settings and 'GoldUi.disclosure(parent,title)' in settings
    assert 'String[] names={"Mods","Texturas","Pistas","Legacy"};' in settings
    assert 'ic_tab_textures' in settings and 'ic_tab_tracks' in settings and 'ic_tab_legacy' in settings
    assert 'Tienda de mods DKR-R' not in settings
    assert 'buildModStorePanel(' not in settings and 'refreshModStore()' not in settings and 'installFromStore(item)' not in settings
    assert 'Importa un archivo .xdelta o un paquete Legacy desde el almacenamiento local' in settings
    assert not re.search(r'[\U0001F300-\U0001FAFF]', settings)
    for resource in ('ic_tab_textures.xml','ic_tab_tracks.xml','ic_tab_store.xml','ic_tab_legacy.xml'):
        assert (ROOT/'android/app/src/main/res/drawable'/resource).is_file()


def test_real_store_api_paging_and_download_integrity():
    assert 'https://dkr-mod-library-api.ross-macgregorbars.workers.dev' in store
    assert 'https://positron-portal.com/dkr-r/index.html' in store
    assert '"/v1/catalogue"' in store and 'nextCursor' in store
    assert '"/v1/launcher/releases/"' in store
    assert 'SHA-256 no coincide' in store and 'trustedDownloadUrl' in store
    assert 'setInstanceFollowRedirects(false)' in store
    assert 'positron-portal.com/dkr-r/downloads/' in store
    assert 'CATEGORY' not in store or 'category' in store


def test_legacy_rom_requirement_is_enforced_in_java_and_native():
    expected = '7de1a8fb2a9558cfc3d9ad4497df698c1e89cf7095ac1531557df2af40ba8bcf'
    assert expected in legacy and expected in read('platform/rom_validation.c')
    assert 'US 1.1' in legacy and 'US 1.0' in legacy and '12 MiB' in legacy
    assert 'rom-base.json' in legacy and 'baseRomSha1' in legacy
    assert 'game.rom' in legacy and 'game.rom' in activity
    assert 'nativeApplyXdelta' in legacy or 'nativeApplyXdelta' in read('android/app/src/main/java/org/goldenballoon/mobile/LegacyDelta.java')
    assert 'dkr_rom_validate_image' in jni and 'us.v80' in jni and 'us.v77' in jni
    assert 'expected_build' in jni
    assert 'Este mod Legacy ya está instalado' in legacy
    assert 'se intentará restaurar la instalación' in legacy


def test_xdelta_is_pinned_decoder_only_and_compiled_per_android_abi():
    assert 'ff322e592383227b0d65ddfde7e0e5bbc504dc15' in cmake
    assert 'XD3_ENCODER=0' in cmake and 'XD3_MAIN=0' in cmake
    assert 'target_link_libraries(${MDKR_TARGET} PRIVATE GoldenBalloonXDelta)' in read('CMakeLists.txt')
    assert 'armeabi-v7a' in build and 'arm64-v8a' in build
    assert 'MDKR_ROM_ALLOW_MODIFIED' in jni and 'gb_write_atomic' in jni
    assert 'SHA-256 mismatch' in cmake or 'SHA-256 mismatch' in notes


def test_scope_and_known_runtime_boundaries_are_documented():
    assert 'Store format boundaries' in notes
    assert '.bps' in notes and 'rt64.json' in notes and '.dkrmap' in notes
    assert 'ROM original no se modifica' in settings
    assert 'game.rom sin modificar' in settings or 'La ROM original no se sobrescribe' in settings
