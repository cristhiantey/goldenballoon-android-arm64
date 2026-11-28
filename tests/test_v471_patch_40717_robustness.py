"""Regression contracts for Golden Balloon V4.7.1 versionCode 40717.
These checks complement, but do not replace, Android-device and native integration tests.
"""
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
def read(path): return (ROOT/path).read_text(encoding='utf-8')

def test_store_removed_from_ui_and_memory_cache_protection_remains_available():
    manifest=read('android/app/src/main/AndroidManifest.xml')
    settings=read('android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java')
    activity=read('android/app/src/main/java/org/goldenballoon/mobile/GameActivity.java')
    store=read('android/app/src/main/java/org/goldenballoon/mobile/ModStoreClient.java')
    diagnostics=read('android/app/src/main/java/org/goldenballoon/mobile/CrashDiagnostics.java')
    assert 'android:largeHeap="true"' in manifest
    assert 'Executors.newSingleThreadExecutor()' in settings
    assert 'Tienda de mods DKR-R' not in settings
    assert 'buildModStorePanel(' not in settings and 'refreshModStore()' not in settings
    assert 'void onMemoryPressure()' in settings
    assert 'Runtime.getRuntime().maxMemory()' in store and 'heap / 32L' in store
    assert 'Bitmap.Config.RGB_565' in store and 'Math.min(320' in store and 'Math.min(180' in store
    assert 'crash-exception-latest.txt' in diagnostics and 'Thread.setDefaultUncaughtExceptionHandler' in diagnostics
    assert 'ModStoreClient.trimCoverCache()' in activity

def test_xdelta_output_window_secondary_and_rom_safety():
    cmake=read('cmake/gb_legacy_delta.cmake')
    jni=read('platform/android/legacy_delta_jni.c')
    legacy=read('android/app/src/main/java/org/goldenballoon/mobile/LegacyModManager.java')
    assert 'SECONDARY_FGK=1' in cmake and 'SECONDARY_DJW=1' in cmake and 'SECONDARY_LZMA=1' in cmake
    assert 'XD3_HARDMAXWINSIZE=67108864' in cmake and 'GB_LEGACY_MAX_OUTPUT DKR_ROM_MAX_SIZE_BYTES' in jni
    assert 'case XD3_INVALID_INPUT' in jni and 'case ENOSPC' in jni and 'case XD3_INTERNAL' in jni
    assert 'dkr_rom_validate_image_for_build(output' in jni and 'MDKR_ROM_ALLOW_MODIFIED' in jni
    assert 'sha256NormalizedRom' in legacy and '0x37&&b==0x80' in legacy and '0x40&&b==0x12' in legacy
    assert 'extractXdeltaChain' in legacy and 'patches.txt' in legacy and 'compareNatural' in legacy
    assert 'size_t wipe = written <= output_capacity' in jni
    assert 'validateXdeltaMagic' in legacy and 'expectedSha' in legacy

def test_signaling_health_retries_real_lan_code_and_version_identity():
    api=read('android/app/src/main/java/org/goldenballoon/mobile/InternetRoomApi.java')
    settings=read('android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java')
    room=read('android/app/src/main/java/org/goldenballoon/mobile/NativeRoom.java')
    activity=read('android/app/src/main/java/org/goldenballoon/mobile/GameActivity.java')
    build=read('tools/android/build_v47.sh')
    pack=read('tools/android/package_sdk.py')
    assert 'CONNECT_TIMEOUT_MS = 15000' in api and 'READ_TIMEOUT_MS = 30000' in api
    assert 'awaitHealthy' in api and 'Despertando servidor' in api and 'attempt <= 3' in api
    assert 'Idempotency-Key' in api and 'idempotentResponses' in read('server/p2p-signaling/server.js')
    assert 'BuildFeatures.SIGNALING_URL' in api and 'GB_SIGNALING_URL' in build and "'40800'" in pack
    assert 'room.hostLan()' in activity and 'room.joinLan(invite)' in activity
    assert 'GBLAN://' in room and 'new InetSocketAddress("0.0.0.0",PORT)' in room
    assert 'startLanRoom(true' in settings and 'startLanRoom(false' in settings
    assert 'largeHeap' in pack and 'org.goldenballoon.mobile' in activity
