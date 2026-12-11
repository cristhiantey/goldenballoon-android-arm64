"""PATCH24 launcher responsiveness and ROM compatibility UI contracts."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]

def read(rel):
    return (ROOT / rel).read_text(encoding="utf-8")

def test_launcher_respects_system_bars_and_constrains_tablet_content():
    launcher = read("android/app/src/main/java/org/goldenballoon/mobile/LauncherActivity.java")
    assert "scroll.setOnApplyWindowInsetsListener" in launcher
    assert "insets.getSystemWindowInsetTop()" in launcher
    assert "insets.getSystemWindowInsetBottom()" in launcher
    assert "Math.min(760, screenWidthDp - 32)" in launcher
    assert "scroll.setFillViewport(true)" in launcher

def test_actions_stack_on_narrow_screens_and_wrap_text():
    launcher = read("android/app/src/main/java/org/goldenballoon/mobile/LauncherActivity.java")
    assert "boolean stack = widthDp < (columns == 3 ? 560 : 360)" in launcher
    assert "t.setSingleLine(false)" in launcher
    assert "t.setMaxLines(4)" in launcher
    assert "select.setCompoundDrawablesWithIntrinsicBounds(null,getDrawable(R.drawable.ic_tab_repository),null,null)" in launcher
    assert "updates.setCompoundDrawablesWithIntrinsicBounds(null,getDrawable(R.drawable.ic_tab_update),null,null)" in launcher

def test_rom_notice_matches_supported_revisions_and_formats():
    launcher = read("android/app/src/main/java/org/goldenballoon/mobile/LauncherActivity.java")
    roms = read("platform/rom_id.c")
    validation = read("platform/rom_validation.c")
    assert "ROM obtenida legalmente" in launcher
    assert "US 1.0 (NTSC-U Rev 0)" in launcher
    assert "US 1.1 (NTSC-U Rev 1)" in launcher
    assert "Europea 1.1 (PAL Rev 1)" in launcher
    assert "rom-base.json" in launcher
    assert "12 MiB (12.582.912 bytes)" in launcher
    assert ".z64, .v64 o .n64" in launcher
    assert '"US 1.1 (NTSC-U, Rev 1)"' in roms and '"European 1.1 (PAL, Rev 1)"' in roms
    assert "clean base ROM must be exactly 12 MiB" in validation
    assert "Variable-size images are accepted only" in validation and "64 MiB" in validation

def test_patch23_release_code_is_monotonic_and_keeps_visible_version():
    build = read("tools/android/build_v47.sh")
    packager = read("tools/android/package_sdk.py")
    assert 'GB_VERSION_CODE="${GB_VERSION_CODE:-40736}"' in build
    assert "GB_VERSION_CODE <= 40735" in build
    assert "os.environ.get('GB_VERSION_CODE','40900')" in packager
    assert "int(version_code) <= 40899" in packager
    assert "os.environ.get('GB_VERSION_NAME','V4.9')" in packager
