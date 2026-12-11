"""PATCH21 cumulative source-level regression guards; these are not device tests."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]

def read(path):
    return (ROOT / path).read_text(encoding="utf-8")


def test_store_removed_from_settings_and_local_import_pages_retained():
    settings = read("android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java")
    client = read("android/app/src/main/java/org/goldenballoon/mobile/ModStoreClient.java")
    activity = read("android/app/src/main/java/org/goldenballoon/mobile/GameActivity.java")
    assert 'String[] names={"Mods","Texturas","Pistas","Legacy"};' in settings
    assert 'Tienda de mods DKR-R' not in settings
    assert 'buildModStorePanel(' not in settings and 'refreshModStore()' not in settings
    assert "Importa un archivo .xdelta o un paquete Legacy desde el almacenamiento local" in settings
    assert 'onHostPause()' in settings and 'onHostResume()' in settings
    assert 'activeSettings.onHostPause()' in activity and 'activeSettings.onHostResume()' in activity
    # Download verification remains in the dormant helper, but no store view invokes it.
    assert 'COVER_CACHE_EPOCH.incrementAndGet()' in client
    assert 'cacheEpoch != COVER_CACHE_EPOCH.get()' in client
    assert 'MAX_COVER_BYTES = 1536 * 1024' in client


def test_character_selection_keeps_bounds_and_transactional_fallback_guards():
    registry = read("platform/modern_character_registry.c")
    runtime = read("platform/modern_character_runtime.c")
    roster = read("game/src/custom_character_roster.c")
    assert "MDKR_MODERN_CHARACTER_MAX" in registry
    assert "mdkr_modern_character_catalog_playable" in runtime
    assert "pending_player_prepare" in runtime
    assert "mdkr_modern_character_clear_player" in runtime
    assert "player < 0 || player >= MDKR_MODERN_CHARACTER_PLAYERS" in runtime
    assert "catalog_indices[player] < -1" in runtime
    assert "cursor->item >= roster->count" in roster
    assert "roster->count - 1" in roster
    # These guards exist in the source, but loading every user asset on a device remains untested.


def test_private_room_codes_are_disabled_across_android_native_and_server():
    settings = read("android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java")
    activity = read("android/app/src/main/java/org/goldenballoon/mobile/GameActivity.java")
    menu = read("game/src/menu.c")
    server = read("server/p2p-signaling/server.js")
    tests = read("server/p2p-signaling/test/server.test.js")
    assert "createRoomButton" not in settings and "joinRoomButton" not in settings
    assert "SALAS PRIVADAS CON CODIGO DESACTIVADAS" not in menu
    assert "private_rooms_disabled" in server
    assert "url.pathname==='/v1/rooms'||url.pathname==='/v1/rooms/join'" in server
    assert "private invite endpoints stay disabled" in tests
    assert "Salas privadas con código no disponibles en PATCH19" not in activity
    assert "quickMatchButton" in settings


def test_patch21_uses_incremented_android_version_code_without_claiming_new_display_version():
    build = read("tools/android/build_v47.sh")
    packaging = read("tools/android/package_sdk.py")
    assert 'GB_VERSION_CODE="${GB_VERSION_CODE:-40736}"' in build
    assert "GB_VERSION_CODE must be numeric and greater than 40735" in build
    assert "version_name=os.environ.get('GB_VERSION_NAME','V4.9')" in packaging and "40899" in packaging
