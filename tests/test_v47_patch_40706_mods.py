#!/usr/bin/env python3
"""Static contracts for V4.7 patch 40706; runtime/device tests remain necessary."""
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
def read(rel): return (ROOT/rel).read_text()
settings=read("android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java")
activity=read("android/app/src/main/java/org/goldenballoon/mobile/GameActivity.java")
catalog=read("android/app/src/main/java/org/goldenballoon/mobile/SettingsCatalog.java")
manager=read("android/app/src/main/java/org/goldenballoon/mobile/ContentPackManager.java")
bridge=read("platform/android/android_bridge.c")
assert '"Mods y texturas"' in settings and 'R.drawable.ic_tab_mods' in settings
assert 'Importar mod / paquete ZIP' in settings and 'Importar pack de texturas ZIP' in settings
assert 'Content.PacksEnabled' in catalog
assert 'ACTION_OPEN_DOCUMENT' in activity and 'IMPORT_CONTENT_PACK' in activity and 'ContentPackManager.importZip' in activity
assert 'pack.ini' in manager and 'KIND_TEXTURE' in manager and 'copyWithSpaceGuard' in manager and 'MIN_REMAINING_STORAGE_BYTES' in manager
assert 'new File(context.getFilesDir(), "mods")' in manager
assert 'int kinds = (hasManifest ? KIND_MOD : 0) | (hasRiceTexture ? KIND_TEXTURE : 0) | (hasTrack ? KIND_TRACK : 0);' in manager
assert 'packageToInstall.renameTo(destination)' in manager
assert 'normalizeWrappedNativePack' in manager and 'rejectRomPatchArchive' in manager
assert 'mdkr_android_native_match_online_active()' in bridge
assert 'if (mdkr_android_native_match_online_active()) return;' in bridge
assert "GB_VERSION_CODE:-40736" in read("tools/android/build_v47.sh")
assert "'40800'" in read("tools/android/package_sdk.py") and "'V4.8'" in read("tools/android/package_sdk.py")
print("PASS: V4.7 patch 40706 mod/textures import and local-online gating contracts; current code 40736")
