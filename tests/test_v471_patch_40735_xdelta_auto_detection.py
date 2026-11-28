"""PATCH35 regression contracts for automatic XDelta/VCDIFF package inspection."""
from pathlib import Path
import json
ROOT = Path(__file__).resolve().parents[1]

def read(path):
    return (ROOT / path).read_text(encoding="utf-8")

def test_package_is_inspected_by_bytes_before_rom_decode():
    manager = read("android/app/src/main/java/org/goldenballoon/mobile/LegacyModManager.java")
    activity = read("android/app/src/main/java/org/goldenballoon/mobile/GameActivity.java")
    probe = manager.split("static String describePackage(", 1)[1].split("static boolean looksLikeXdeltaPackage", 1)[0]
    assert "hasVcdiffMagic(file)" in probe
    assert "isZipFile(file)" in probe
    assert "hasVcdiffMagic(zip,entry)" in probe
    assert "VCDIFF/RFC 3284" in probe
    assert "selectedPatchEntry" in probe and "variante elegida" in probe
    assert "cadena explícita" in probe
    assert "variantes VCDIFF independientes" in probe
    assert "readVcdiffApplicationHeader" in manager
    assert "readVcdiffVarint" in manager
    assert "sourceHint" in manager and "lastIndexOf(\"//\")" in manager
    assert "us.v77" in manager and "us.v80" in manager
    assert r'baserom\\.([a-z0-9]+\\.v\\d+)' in manager
    assert r'expected[_ -]?build\\s*[:=]\\s*([a-z0-9]+\\.v\\d+)' in manager
    assert "El parche declara la revisión base" in manager
    assert "no admitida; solo se permiten us.v77 y us.v80" in manager
    assert "LegacyModManager.describePackage(out,null)" in activity
    assert "LegacyModManager.describePackage(picked,null)" in activity
    assert "LegacyModManager.describePackage(picked,selectedEntry)" in activity
    assert "FORMATO DETECTADO" in activity and "PAQUETE VALIDADO" in activity

def test_decoder_refuses_non_dkr_output_with_structural_reason():
    jni = read("platform/android/legacy_delta_jni.c")
    assert "dkr_rom_validate_image_for_build(output" in jni
    assert "no pasa la validación de Diddy Kong Racing" in jni
    assert "output_info.message[0]" in jni
    assert "Puede ser un mod de otro juego" in jni
    assert "la ROM original permanece intacta" in jni
    assert "output_info.id.decompBuild" in jni

def test_xdelta3_decoder_feature_matrix_and_rom_limits_are_preserved():
    cmake = read("cmake/gb_legacy_delta.cmake")
    jni = read("platform/android/legacy_delta_jni.c")
    assert "SECONDARY_LZMA=1" in cmake
    assert "SECONDARY_DJW=1" in cmake
    assert "SECONDARY_FGK=1" in cmake
    assert "GB_LEGACY_MAX_OUTPUT DKR_ROM_MAX_SIZE_BYTES" in jni
    assert "written != DKR_ROM_SIZE_BYTES" not in jni

def test_patch35_build_identity_advances_without_changing_public_identity():
    build = read("tools/android/build_v47.sh")
    package = read("tools/android/package_sdk.py")
    manifest = read("android/app/src/main/AndroidManifest.xml")
    assert 'GB_VERSION_CODE="${GB_VERSION_CODE:-40736}"' in build
    assert "GB_VERSION_CODE <= 40735" in build
    assert "os.environ.get('GB_VERSION_CODE','40800')" in package
    assert "int(version_code) <= 40799" in package
    assert "V4.7.1" in build and "org.goldenballoon.mobile" in package
    assert 'android:label="Golden Balloon"' in manifest


def test_supplied_dkr_oot_fixture_is_a_single_dkr_vcdiff_case():
    fixture = json.loads((ROOT / "tests/fixtures/dkr_oot64_sample_metadata.json").read_text(encoding="utf-8"))
    assert fixture["readme_title"] == "Diddy Kong Racing - Ocarina of Time"
    assert fixture["patch_size_bytes"] == 429910
    assert fixture["vcdiff_signature_hex"] == "d6c3c400"
    assert fixture["base_rom_build"] == "us.v77"
    assert "README labels the mod version as 1.1" in fixture["base_rom_build_evidence"]
