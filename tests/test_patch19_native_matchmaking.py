"""Cumulative PATCH21 source-level contracts; Android and cross-network tests remain separate."""
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]
def read(path): return (ROOT / path).read_text(encoding="utf-8")

def test_native_quickmatch_has_fixed_deadline_retry_and_stale_worker_guards():
    service = read("android/app/src/main/java/org/goldenballoon/mobile/NativeQuickMatchService.java")
    api = read("android/app/src/main/java/org/goldenballoon/mobile/InternetRoomApi.java")
    menu = read("game/src/menu.c")
    bridge = read("platform/android/android_bridge.c")
    assert "SEARCH_MS = 60_000L" in service
    assert 'postBounded(base, "/v1/matchmaking/quick"' in service
    assert "creationIdempotencyKey" in service and "CountDownLatch" in service
    assert "publishFor(cancelled" in service and "owner != cancelFlag" in service
    assert "HTTP 405" in api and "method_not_allowed" in read("server/p2p-signaling/server.js")
    assert "No se ha encontrado una partida." in menu
    assert "TIEMPO RESTANTE" in menu and "BUSCANDO JUGADOR" in menu
    assert "nativeQuickMatchUpdate" in bridge and "mdkr_android_native_quick_match_get_status" in bridge

def test_native_lobby_reuses_character_portraits_and_game_music():
    menu = read("game/src/menu.c")
    assert "gb_v4_quickmatch_portraits_load" in menu and "menu_assetgroup_load(sGbV4QuickMatchPortraitTextures)" in menu
    assert "gRacerPortraits[racerIndices[racer]]" in menu
    assert "DIDDY  /  BANJO  /  TIPTUP  /  PIPSY" in menu
    assert "music_play(SEQUENCE_MAIN_LOBBY_AREA)" in menu
    assert "gb_v4_quickmatch_portraits_free();" in menu and "menu_assetgroup_free(sGbV4QuickMatchPortraitTextures)" in menu

def test_free_relay_catalog_matches_native_aemupostoffice_protocol():
    client = read("platform/android/v4_online_client.c")
    server = read("server/p2p-signaling/server.js")
    docs = read("server/p2p-signaling/README.md")
    assert "AemuPostoffice" in client and "TCP 27312" in client and "TCP 27313" in client
    assert "relay-sa.arenaanywhere.site" in client and '"SA"' in client
    assert "availability:'third_party_unverified'" in server
    assert "Public relay servers are community-operated" in server
    assert "coturn/ICE/TURN is not wired into this custom transport" in docs

def test_store_has_nonfatal_memory_pressure_fallback():
    settings = read("android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java")
    client = read("android/app/src/main/java/org/goldenballoon/mobile/ModStoreClient.java")
    assert 'Tienda de mods DKR-R' not in settings
    assert 'buildModStorePanel(' not in settings and 'refreshModStore()' not in settings
    assert 'void onMemoryPressure()' in settings
    assert "MAX_COVER_BYTES = 1536 * 1024" in client
    assert "Math.min(320" in client and "Math.min(180" in client
