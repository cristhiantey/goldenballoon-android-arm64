"""PATCH35 contracts for VCDIFF signature detection, ZIP alternatives and visible status.

These are source-level regression checks. They do not replace native decode tests
against a legally obtained clean DKR ROM or an Android-device run.
"""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def read(path):
    return (ROOT / path).read_text(encoding="utf-8")


def test_detects_xdelta_by_vcdiff_signature_not_filename_extension():
    manager = read("android/app/src/main/java/org/goldenballoon/mobile/LegacyModManager.java")
    activity = read("android/app/src/main/java/org/goldenballoon/mobile/GameActivity.java")
    assert "boolean isZip=isZipFile(candidate), isXdelta=hasVcdiffMagic(candidate)" in manager
    assert "static boolean looksLikeXdeltaPackage(File file)" in manager
    assert "return in.read()==0xd6&&in.read()==0xc3&&in.read()==0xc4&&in.read()==0" in manager
    assert "selection-" in activity and '".bin"' in activity
    assert "LegacyModManager.describePackage(out,null)" in activity
    assert "lower.endsWith(\".xdelta3\")" in manager
    assert "lower.endsWith(\".xd3\")" in manager
    assert "lower.endsWith(\".vcdiff\")" in manager
    assert "lower.endsWith(\".vcd\")" in manager
    assert "lower.endsWith(\".delta\")" in manager


def test_multiple_patches_without_manifest_are_alternatives_never_an_implicit_chain():
    manager = read("android/app/src/main/java/org/goldenballoon/mobile/LegacyModManager.java")
    activity = read("android/app/src/main/java/org/goldenballoon/mobile/GameActivity.java")
    options = manager.split("static List<String> listPatchOptions", 1)[1].split("private static boolean isPatchCandidateName", 1)[0]
    extractor = manager.split("private static List<File> extractXdeltaChain", 1)[1].split("private static int compareNatural", 1)[0]
    assert "if(manifest||names.size()<2)return Collections.emptyList()" in options
    assert "return Collections.unmodifiableList(names)" in options
    assert "else if(selectedPatchEntry!=null)" in extractor
    assert "else if(names.size()==1)" in extractor
    assert "varias" in extractor or "independientes" in extractor
    assert "No se encadenarán automáticamente" in extractor
    assert "showLegacyPatchChoices" in activity
    assert "Este ZIP contiene variantes independientes" in activity
    assert "prepareLegacyImport(archive,archiveName,variants.get(which))" in activity
    assert "cancelLegacyPatchChoices(archive)" in activity
    assert "IMPORTACIÓN CANCELADA" in activity
    assert "patches.txt" in extractor and "patches.manifest" in extractor


def test_import_feedback_is_persistent_rom_specific_and_reports_failure_reason():
    activity = read("android/app/src/main/java/org/goldenballoon/mobile/GameActivity.java")
    settings = read("android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java")
    assert "MOD COMPATIBLE · "+'"+romLabel+"' in activity
    assert "Diddy Kong Racing US 1.0 (us.v77)" in activity
    assert "Diddy Kong Racing US 1.1 (us.v80)" in activity
    assert "updateLegacyImportStatus(message,1)" in activity
    assert "NO APLICADO · compatibilidad no confirmada." in activity
    assert "setTitle(\"Parche XDelta no compatible / no aplicado\")" in activity
    assert "void updateLegacyImportStatus(String message,int state)" in settings
    assert "pendingLegacyStatus=message" in settings
    assert "pendingLegacyStatusState==1" in settings and "pendingLegacyStatusState==2" in settings
    assert "ESTADO XDELTA · pendiente de verificar" in settings


def test_xdelta3_secondary_decoders_and_rom_engine_limits_are_preserved():
    cmake = read("cmake/gb_legacy_delta.cmake")
    jni = read("platform/android/legacy_delta_jni.c")
    manager = read("android/app/src/main/java/org/goldenballoon/mobile/LegacyModManager.java")
    assert "SECONDARY_LZMA=1" in cmake
    assert "SECONDARY_DJW=1" in cmake
    assert "SECONDARY_FGK=1" in cmake
    assert "ff322e592383227b0d65ddfde7e0e5bbc504dc15" in cmake
    assert "patch_size < 4" in jni and "patch[0] != 0xd6" in jni
    assert "GB_LEGACY_MAX_OUTPUT DKR_ROM_MAX_SIZE_BYTES" in jni
    assert "written != DKR_ROM_SIZE_BYTES" not in jni
    assert "dkr_rom_validate_image_for_build(output" in jni
    assert "BUILD_US10" in manager and "BUILD_US11" in manager
    assert "writes only a managed ROM copy" in jni


def test_patch34_advances_internal_code_but_keeps_public_identity():
    build = read("tools/android/build_v47.sh")
    packager = read("tools/android/package_sdk.py")
    manifest = read("android/app/src/main/AndroidManifest.xml")
    assert 'GB_VERSION_CODE="${GB_VERSION_CODE:-40736}"' in build
    assert "GB_VERSION_CODE <= 40735" in build
    assert "os.environ.get('GB_VERSION_CODE','40800')" in packager
    assert "int(version_code) <= 40799" in packager
    assert 'GB_VERSION_NAME="${GB_VERSION_NAME:-V4.7.1}"' in build
    assert "root.set('package','org.goldenballoon.mobile')" in packager
    assert 'android:label="Golden Balloon"' in manifest
