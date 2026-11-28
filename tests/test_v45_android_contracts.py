#!/usr/bin/env python3
"""Static contracts for Android V4.7 changes; not a substitute for device tests."""
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[1]

def read(path):
    return (ROOT / path).read_text(encoding="utf-8")

def require(condition, message):
    if not condition:
        raise AssertionError(message)

cmake = read("CMakeLists.txt")
android_block = cmake.split("if(ANDROID)\n    # Android V4.3 deliberately ships a single graphics route: OpenGL ES.", 1)[1].split("else()", 1)[0]
require("MDKR_VULKAN_BACKEND=1" not in android_block,
        "Android target still defines the Vulkan backend")
require("platform/android/vulkan_probe.c" not in cmake,
        "Removed Vulkan preflight is still included in CMake")
require("list(REMOVE_ITEM FAST3D_SOURCES" in cmake and "${CMAKE_SOURCE_DIR}/platform/fast3d/gfx_vulkan.c" in cmake,
        "Android source list does not explicitly exclude the Vulkan renderer TU")
require("MGB64_PORTMASTER_GLES=1" in android_block,
        "Android target has not enabled the OpenGL ES route")

pkg = read("tools/android/package_sdk.py")
require("os.environ.get('GB_VERSION_CODE','40800')" in pkg and "os.environ.get('GB_VERSION_NAME','V4.8')" in pkg,
        "Android packager must keep visible V4.8 and current versionCode default")
require("libgbprobe.so" not in pkg,
        "Old Vulkan probe library remains packaged")
require("org.goldenballoon.mobile" in pkg,
        "Application package identity is not preserved")

bridge = read("platform/android/android_bridge.c")
require('setenv("MDKR_RENDERER", "gl", 1)' in bridge,
        "Native Android startup does not force OpenGL ES")
require('unsetenv("GB_VULKAN")' in bridge,
        "Legacy Vulkan environment override is not cleared")
require("nativeBootRenderer" not in bridge and "nativeVulkanFailed" not in bridge,
        "Old Vulkan JNI path remains")
require('(void)remove("session-previous.log")' in bridge and 'freopen("session.log", "w", stdout)' in bridge,
        "Native session log must start clean and not retain a stale previous-session file")
require('rename("session.log", "session-previous.log")' not in bridge,
        "Legacy log rotation still mixes sessions in diagnostic exports")

launcher = read("android/app/src/main/java/org/goldenballoon/mobile/LauncherActivity.java")
for label in ("Gráficos · Automático", "Gráficos · OpenGL normal", "Gráficos · Super Lite"):
    require(label in launcher, f"Missing launcher profile: {label}")
require("requestedRenderer" not in launcher and "Reevaluar Vulkan" not in launcher,
        "Legacy renderer/Vulkan controls may remain in the launcher")
require('"shownVersionCode"' in launcher and "setOnShowListener" in launcher,
        "Welcome dialog is not persisted after showing")
require('"Importar partidas"' in launcher and 'PICK_SAVES' in launcher,
        "Launcher save import entry point is absent")
require("Mods" not in launcher,
        "The Mods section is still exposed by the launcher")

crash = read("android/app/src/main/java/org/goldenballoon/mobile/CrashDiagnostics.java")
for token in ('sessionId', 'availableMemoryBytes', 'processPssKiB', 'exceptionStack',
              'MAX_EVENTS_BYTES', 'inspectPrevious', 'MediaStore.Downloads.EXTERNAL_CONTENT_URI'):
    require(token in crash, f"Missing crash diagnostic capability: {token}")
require('"clean", true' in crash and '"clean", false' in crash,
        "Crash diagnostic does not distinguish clean/unexpected termination")

save = read("android/app/src/main/java/org/goldenballoon/mobile/SaveDataManager.java")
for token in ('512', '64L*1024*1024', 'saves.import.tmp', 'saves.import.old',
              'saves.import.rejected', 'saves.import.state', 'part.equals("..")', 'getCanonicalPath()',
              'validateSaveTree(tmp)', 'validateSaveTree(saves)'):
    require(token in save, f"Missing guarded save import check: {token}")

probe = read("android/app/src/main/java/org/goldenballoon/mobile/DeviceProbe.java")
require('System.loadLibrary("gbprobe")' not in probe, "Vulkan probe is still dynamically loaded")
require('result.putString("renderer","OpenGL ES")' in probe, "Probe does not report GLES")

settings = read("android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java")
require('"Video.RenderScale","0.5"' in settings, "Super Lite does not request the internal scale reduction")
require('"Video.MSAA","0"' in settings, "Super Lite does not disable MSAA")

pause = read("game/src/online/online_race_pause.c")
require("LOCAL ONLY" in pause and "THE RACE KEEPS GOING" in pause,
        "Pause implementation changed; review protocol contract before release")
character_map = read("game/src/online/online_character_map.c")
require("mdkr_online_character_to_engine" in character_map,
        "Canonical online character-to-engine mapping is missing")
require((ROOT / "tests/test_v44_online_character_map.c").is_file(),
        "Isolated online character-map test is missing")
require((ROOT / "tests/android/SaveDataManagerHostTest.java").is_file(),
        "Save-data host test is missing")

# V4.7: network details remain folded into custom-server options and settings recover.
require("onlineHosts" not in settings and "Multijugador online · servidores públicos" not in settings,
        "Legacy public-server controls remain visible in settings")
game_activity = read("android/app/src/main/java/org/goldenballoon/mobile/GameActivity.java")
require("nativeOnlineConfig(false" in game_activity and "onlineEnabled" in game_activity,
        "Android must not start legacy online/relay probes from saved settings")
mobile_prefs = read("android/app/src/main/java/org/goldenballoon/mobile/MobilePrefs.java")
require("mobile-settings-backup.json" in mobile_prefs and "preserveCorruptPrimary" in mobile_prefs,
        "Settings backup/recovery path is missing")
require("Restore the repaired primary immediately" in mobile_prefs and "writeAtomic(file, loaded.toString()" in mobile_prefs,
        "Recovered preferences are not restored to the primary file")
require("getHistoricalProcessExitReasons" in crash and "REASON_LOW_MEMORY" in crash and "REASON_CRASH_NATIVE" in crash,
        "Crash report does not use Android's process-exit diagnostic reasons")
launcher_v44 = launcher
require("TELEGRAM_INVITE" in launcher_v44 and "Enviar registros a Telegram" in launcher_v44 and "ClipData.newUri" in launcher_v44,
        "Crash dialog does not share a diagnostics ZIP to Telegram")
require("mdkr_online_character_from_engine" in read("game/src/menu.c"),
        "Native-room retail racer IDs are not reverse-mapped before launch")
native_menu = read("game/src/menu.c")
native_menu_root = native_menu.split("static void gb_v4_title_multiplayer_render", 1)[1].split("static s32 gb_v4_online_character_from_engine", 1)[0]
require("MULTIJUGADOR ONLINE" not in native_menu_root,
        "Legacy online multiplayer option remains in the Android title menu")
require((ROOT / "tools/android/build_v47.sh").is_file(), "V4.7 build wrapper is missing")

build = read("tools/android/build.py")
require("'arm64-v8a', 'armeabi-v7a'" in build, "Build script lost one of the ARM ABIs")

print("PASS: Android V4.7 static contracts (GLES, profiles, fresh logs, diagnostics, settings recovery, multiplayer roster, version, ABIs).")
print("LIMITATION: P2P pause is still local-only by design; WAN rollback/start-up and device runtime need testing.")
