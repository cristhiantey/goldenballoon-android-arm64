"""PATCH33 regression: ZIP XDelta without a manifest inherits the verified ROM."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def read(path):
    return (ROOT / path).read_text(encoding="utf-8")


def test_zip_base_is_inferred_only_after_clean_rom_verification():
    manager = read("android/app/src/main/java/org/goldenballoon/mobile/LegacyModManager.java")
    prepare = manager.split("static Installed prepare(", 1)[1].split("static boolean looksLikeXdeltaPackage", 1)[0]
    assert prepare.index("LauncherActivity.nativeValidate(source.getAbsolutePath())") < prepare.index("String sourceBuild=cleanRomBuild(source)")
    assert prepare.index("String sourceBuild=cleanRomBuild(source)") < prepare.index("readBaseSpec(candidate,sourceBuild)")
    assert "private static BaseSpec readBaseSpec(File zip,String detectedBuild)" in manager
    assert "if(spec==null)return new BaseSpec(detectedBuild)" in manager
    assert "if(!BUILD_US10.equals(detectedBuild)&&!BUILD_US11.equals(detectedBuild))" in manager


def test_explicit_manifest_and_native_decoder_remain_strict():
    manager = read("android/app/src/main/java/org/goldenballoon/mobile/LegacyModManager.java")
    jni = read("platform/android/legacy_delta_jni.c")
    assert 'if(j.optInt("schema",0)!=1)' in manager
    assert 'REQUIRED_US10_SHA1.equalsIgnoreCase(j.optString("baseRomSha1",""))' in manager
    assert 'REQUIRED_US11_SHA256.equalsIgnoreCase(j.optString("baseRomSha256",""))' in manager
    assert "if(!sourceBuild.equals(baseSpec.build))throw new IOException" in manager
    assert 'strcmp(source_info.id.decompBuild, expected_build) != 0' in jni
    assert 'strcmp(output_info.id.decompBuild, expected_build) != 0' in jni
    assert "dkr_rom_validate_image_for_build(output" in jni
    assert "written != DKR_ROM_SIZE_BYTES" not in jni
    assert "GB_LEGACY_MAX_OUTPUT DKR_ROM_MAX_SIZE_BYTES" in jni
    assert "gb_write_atomic(output_name" in jni


def test_ui_copy_no_longer_claims_zip_without_manifest_means_us11():
    settings = read("android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java")
    launcher = read("android/app/src/main/java/org/goldenballoon/mobile/LauncherActivity.java")
    manager = read("android/app/src/main/java/org/goldenballoon/mobile/LegacyModManager.java")
    assert "los ZIP sin rom-base.json usan la revisión de la ROM limpia importada" in settings
    assert "Los .xdelta sueltos y los ZIP sin rom-base.json usan la revisión real de game.rom" in manager
    assert "Los de US 1.0 necesitan un rom-base.json explícito" not in launcher


def test_release_identity_advances_without_changing_package_or_visible_version():
    build = read("tools/android/build_v47.sh")
    packager = read("tools/android/package_sdk.py")
    manifest = read("android/app/src/main/AndroidManifest.xml")
    assert 'GB_VERSION_CODE="${GB_VERSION_CODE:-40736}"' in build
    assert "GB_VERSION_CODE <= 40735" in build
    assert "os.environ.get('GB_VERSION_CODE','40900')" in packager
    assert "int(version_code) <= 40899" in packager
    assert "GB_VERSION_NAME:-V4.7.1" in build
    assert "root.set('package','org.goldenballoon.mobile')" in packager
