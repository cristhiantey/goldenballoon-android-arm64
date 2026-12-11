"""PATCH15 contracts: searchable global quick match, direct UDP probe repair, and honest mod compatibility UI."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]

def read(rel):
    return (ROOT / rel).read_text(encoding="utf-8")


def test_patch15_build_metadata_and_version_identity():
    build = read("tools/android/build_v47.sh")
    packager = read("tools/android/package_sdk.py")
    assert "GB_VERSION_CODE:-40736" in build
    assert "GB_VERSION_CODE <= 40735" in build
    assert "os.environ.get('GB_VERSION_CODE','40900')" in packager
    assert "int(version_code) <= 40899" in packager
    assert "GB_VERSION_NAME','V4.9'" in packager
    assert "org.goldenballoon.mobile" in read("android/app/src/main/java/org/goldenballoon/mobile/LauncherActivity.java")


def test_quick_match_has_global_public_lobby_and_no_fake_native_fallback():
    settings = read("android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java")
    server = read("server/p2p-signaling/server.js")
    assert 'count+" jugadores"' in settings
    assert 'playerNameInput' in settings and 'lobbySearchInput' in settings
    assert 'Escanear jugadores globales' in settings
    assert 'La búsqueda dura hasta 60 segundos' in settings
    assert '/v1/matchmaking/lobbies?build=4.7&mode=race&maxPlayers=' in settings
    assert 'Servidor requerido' in settings
    assert 'nativeP2pLaunch' not in settings
    assert "url.pathname==='/v1/matchmaking/lobbies'" in server
    assert "regionScope:'global'" in server
    assert "!playerNames.some(name=>name.toLocaleLowerCase('en-US').includes(nameQuery))" in server
    assert 'p2pPlayerCount' in settings and 'p2pPlayerName' in settings
    assert 'CN · China' in settings and "'CN'" in server


def test_canceling_queue_leaves_other_players_and_direct_probe_accepts_delayed_ack():
    server = read("server/p2p-signaling/server.js")
    p2p = read("platform/android/v41_p2p_udp.h")
    loopback = read("tests/test_v41_p2p_udp_loopback.c")
    assert 'room.players=room.players.filter(p=>p.token!==a.token)' in server
    assert "queueTouch(room.queueKey,room.code)" in server
    assert 'uint32_t age=(uint32_t)((uint32_t)now-stamp);' in p2p
    assert 'if(age>3000u)return 0;' in p2p
    assert 'valid delayed probe ACK was rejected' in loopback


def test_store_ui_is_removed_and_legacy_catalog_validator_stays_separate():
    settings = read("android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java")
    store = read("android/app/src/main/java/org/goldenballoon/mobile/ModStoreClient.java")
    assert 'item.coverImageUrl' not in settings and 'item.galleryImageUrls' not in settings
    assert 'buildModStorePanel(' not in settings and 'refreshModStore()' not in settings
    assert 'PENDIENTE DE VALIDACIÓN' in store
    assert 'INCOMPATIBLE' in store
    assert 'COMPATIBLE CONDICIONAL' in store
    assert 'buildRequirements(row, release)' in store
    assert 'testedPlatforms' in store and 'baseRomSha256' in store
    assert 'String.join(' not in store  # avoid API-dependent convenience on older Android runtimes
    assert 'MAX_COVER_BYTES' in store and 'isSafeImageUrl' in store


def test_notes_disclose_deployment_and_nat_limitations():
    notes = read("V4_7_PATCH_40715_GLOBAL_MATCHMAKING_MOD_VISUALS.md")
    assert 'URL HTTPS pública' in notes
    assert 'China' in notes and 'región' in notes.lower()
    assert 'NAT' in notes and 'relay' in notes.lower()
    assert 'sin SDK Android' in notes
