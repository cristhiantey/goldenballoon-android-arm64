"""PATCH29 contracts for ROM-aware XDelta selection and verified-ROM status.
Static/source tests only; Android native/device execution is documented separately.
"""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def read(path):
    return (ROOT / path).read_text(encoding="utf-8")


def test_loose_xdelta_and_zip_without_manifest_use_the_verified_imported_rom():
    manager = read("android/app/src/main/java/org/goldenballoon/mobile/LegacyModManager.java")
    prepare = manager.split("static Installed prepare(", 1)[1].split("static boolean looksLikeXdeltaPackage", 1)[0]
    assert prepare.index("String romError=LauncherActivity.nativeValidate(source.getAbsolutePath())") < prepare.index("String sourceBuild=cleanRomBuild(source)")
    assert "BaseSpec baseSpec=isZip?readBaseSpec(candidate,sourceBuild):new BaseSpec(sourceBuild)" in prepare
    assert "private static BaseSpec readBaseSpec(File zip,String detectedBuild)" in manager
    assert "if(spec==null)return new BaseSpec(detectedBuild)" in manager
    assert "if(!sourceBuild.equals(baseSpec.build))throw new IOException" in prepare
    assert '"baseRomBuild", "us.v77"' not in manager  # never guess a package's source revision
    assert "Los .xdelta sueltos y los ZIP sin rom-base.json usan la revisión real de game.rom" in manager
    assert 'nativeApplyXdelta(current.getAbsolutePath(),chain.get(i).getAbsolutePath(),next.getAbsolutePath(),i>0,expectedBuild)' in prepare


def test_xdelta_base_remains_exact_but_managed_output_is_variable_and_validated():
    jni = read("platform/android/legacy_delta_jni.c")
    validation = read("platform/rom_validation.h")
    cmake = read("cmake/gb_legacy_delta.cmake")
    assert "#define GB_LEGACY_MAX_OUTPUT DKR_ROM_MAX_SIZE_BYTES" in jni
    assert "#define DKR_ROM_SIZE_BYTES      0x00C00000u" in validation
    assert "#define DKR_ROM_MAX_SIZE_BYTES  0x04000000u" in validation
    assert "written != DKR_ROM_SIZE_BYTES" not in jni
    assert "dkr_rom_validate_image_for_build(output" in jni
    assert "validatedRomEnd" in validation
    assert "dkr_rom_validate_image_for_build(output" in jni
    assert "XD3_HARDMAXWINSIZE=67108864" in cmake  # window support is distinct from output-buffer capacity
    assert "ROM original intacta" in jni


def test_verified_revision_has_green_compatibility_badge_and_unknown_stays_unverified():
    info = read("android/app/src/main/java/org/goldenballoon/mobile/RomBuildInfo.java")
    launcher = read("android/app/src/main/java/org/goldenballoon/mobile/LauncherActivity.java")
    activity = read("android/app/src/main/java/org/goldenballoon/mobile/GameActivity.java")
    assert "static boolean isVerifiedBuild(String build)" in info
    assert "isVerifiedBuild(build) ? VERIFIED_GREEN : UNVERIFIED_TEXT" in info
    assert "ROM COMPATIBLE · US 1.0 verificada" in info and "ROM COMPATIBLE · US 1.1 verificada" in info
    assert "XDelta: los .xdelta y ZIP sin manifiesto usan esta ROM verificada" in info
    assert "Legacy/XDelta: base PAL no admitida" in info
    assert "Mods: compatibilidad no confirmada" in info
    assert "romVersionIndicator.setBackgroundColor(RomBuildInfo.indicatorBackground(null))" in launcher
    assert "refreshStoredRomStatus();" in launcher
    assert "LegacyModManager.selectedRomBuild(LauncherActivity.this)" in launcher
    assert "request != romStatusGeneration" in launcher
    assert "showRomStatus(verifiedBuild)" in launcher
    assert "romVersionBadge.setBackgroundColor(RomBuildInfo.indicatorBackground(selectedRomBuild))" in activity


def test_release_identity_and_versioncode_advance_without_changing_package_or_visible_name():
    build = read("tools/android/build_v47.sh")
    packager = read("tools/android/package_sdk.py")
    manifest = read("android/app/src/main/AndroidManifest.xml")
    cmake = read("CMakeLists.txt")
    launcher = read("android/app/src/main/java/org/goldenballoon/mobile/LauncherActivity.java")
    assert '"crash-exception-latest.txt"' in launcher
    assert 'GB_VERSION_CODE="${GB_VERSION_CODE:-40736}"' in build
    assert 'GB_VERSION_CODE <= 40735' in build
    assert "os.environ.get('GB_VERSION_CODE','40800')" in packager
    assert "int(version_code) <= 40799" in packager
    assert 'GB_VERSION_NAME="${GB_VERSION_NAME:-V4.7.1}"' in build
    assert "root.set('package','org.goldenballoon.mobile')" in packager
    assert "ROM-aware XDelta" in cmake and "VERSION_us_v77" in cmake
