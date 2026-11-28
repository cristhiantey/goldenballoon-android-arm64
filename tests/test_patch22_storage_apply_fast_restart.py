"""Static PATCH23 cumulative contracts; Android device/build testing remains separate."""
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]

def read(path):
    return (ROOT / path).read_text(encoding="utf-8")

def test_apply_footer_tracks_local_settings_cheats_and_content_changes():
    settings = read("android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java")
    activity = read("android/app/src/main/java/org/goldenballoon/mobile/GameActivity.java")
    assert "localSettingsPending" in settings and "contentRestartPending" in settings
    assert "boolean visible=hasNativeChanges() || localSettingsPending || contentRestartPending;" in settings
    assert "applyFooter.setVisibility(visible?View.VISIBLE:View.GONE)" in settings
    assert 'markLocalSettingsChanged();' in settings
    assert 'GameActivity.nativeMagicCheat(bit,enabled);markLocalSettingsChanged();' in settings
    assert 'markContentChangesPending()' in activity
    assert 'prefs.put("settingsApplyPending",true)' in activity
    assert 'prefs.put("contentRestartPending",contentRestartPending)' in settings
    assert 'contentRestartPending=prefs.flag("contentRestartPending",false)' in settings
    assert 'persistConfigurationInputs();' in settings
    assert 'setPositiveButton(enable?"Activar":"Desactivar"' in settings
    assert 'Paquete respaldado y retirado. Pulsa «Reiniciar y aplicar»' in settings

def test_fast_restart_waits_for_process_exit_without_fixed_long_sleep():
    launcher = read("android/app/src/main/java/org/goldenballoon/mobile/LauncherActivity.java")
    activity = read("android/app/src/main/java/org/goldenballoon/mobile/GameActivity.java")
    assert "awaitNativeExitThenLaunch" in launcher
    assert "postDelayed(() -> awaitNativeExitThenLaunch(attempt + 1), 50L)" in launcher
    assert "attempt < 80" in launcher
    assert "startActivity(launch)" in activity
    assert "no 700 ms" in activity

def test_joystick_pointer_stays_owned_by_initial_touch():
    touch = read("android/app/src/main/java/org/goldenballoon/mobile/TouchControls.java")
    assert "action==MotionEvent.ACTION_DOWN||action==MotionEvent.ACTION_POINTER_DOWN" in touch
    assert "stickId=e.getPointerId(changed)" in touch
    assert "if(entry.getKey()==stickId)" in touch

def test_patch21_internal_storage_path_is_retained_in_java_and_native_runtime():
    packager = read("tools/android/package_sdk.py")
    cmake = read("CMakeLists.txt")
    bridge = read("platform/android/android_bridge.c")
    launcher = read("android/app/src/main/java/org/goldenballoon/mobile/LauncherActivity.java")
    managers = read("android/app/src/main/java/org/goldenballoon/mobile/ContentPackManager.java")
    assert "getFilesDir()" in launcher and "getFilesDir()" in managers
    assert "SDL_AndroidGetInternalStoragePath()" in bridge
    assert "SDL_AndroidGetExternalStoragePath()" not in bridge
    assert "GB_STORAGE_PROFILE" not in packager
    assert "STORAGE_PROFILE" not in packager
    assert "GB_STORAGE_PROFILE_EXTERNAL" not in cmake
    assert "AppStorage" not in launcher and "AppStorage" not in managers
