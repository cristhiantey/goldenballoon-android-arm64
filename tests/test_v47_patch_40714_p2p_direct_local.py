#!/usr/bin/env python3
"""Regression contracts for PATCH14 direct-first P2P, ROM-aware match and local rooms."""
from pathlib import Path
import shutil
import subprocess

ROOT = Path(__file__).resolve().parents[1]


def read(rel):
    return (ROOT / rel).read_text(encoding="utf-8")


activity = read("android/app/src/main/java/org/goldenballoon/mobile/GameActivity.java")
settings = read("android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java")
local_room = read("android/app/src/main/java/org/goldenballoon/mobile/NativeRoom.java")
client = read("platform/android/v4_online_client.c")
client_h = read("platform/android/v4_online_client.h")
p2p = read("platform/android/v41_p2p_udp.h")
upnp = read("platform/android/v41_p2p_upnp.h")
bridge = read("platform/android/android_bridge.c")
signaling = read("server/p2p-signaling/server.js")
build = read("tools/android/build_v47.sh")
packager = read("tools/android/package_sdk.py")
notes = read("V4_7_PATCH_40714_DIRECT_P2P_MATCH_LOCAL_NOTES.md")


def test_patch14_metadata_and_android_abis():
    assert "GB_VERSION_CODE:-40736" in build
    assert "GB_VERSION_CODE <= 40735" in build
    assert "GB_VERSION_CODE','40800'" in packager
    assert "arm64-v8a,armeabi-v7a" in build
    assert "org.goldenballoon.mobile" in activity
    assert "GB_VERSION_NAME','V4.8'" in packager


def test_gameplay_input_prefers_direct_udp_with_sparse_repair():
    assert "#define GB_P2P_RELAY_REPAIR_EVERY 12u" in client
    assert "const int direct_first = atomic_load(&s_p2p_mode) && input_packet && s_p2p.fd >= 0;" in client
    assert "sent_direct = gb_p2p_send" in client
    assert "if ((!sent_direct || send_repair) && s_relay_fd >= 0)" in client
    assert "if(s_snapshot.in_room) relay_broadcast_locked(&batch,sizeof(batch));" in client
    assert "Control / discovery" in client and "race INPUT packets prefer" in p2p


def test_upnp_is_best_effort_and_stun_does_not_overwrite_mapped_port():
    assert "p2p_try_upnp_async" in client
    assert "pthread_detach(thread)" in client
    assert "NewLeaseDuration>3600" in upnp
    assert "if(!s->upnp_mapped)s->offer.public_port=port^htons(0x2112);" in p2p
    assert "s->offer.public_ip=ip^htonl(0x2112a442);" in p2p
    assert "symmetric NAT/CGNAT may still need fallback" in p2p


def test_native_matchmaking_uses_validated_rom_identity():
    assert "GB_WIRE_ROM_IDENTITY 11u" in client
    assert "normalize_rom_fingerprint" in client
    assert "ROM diferente: la carrera queda bloqueada" in client
    assert "peer->selected=(peer->reported_selected && !peer->rom_mismatch)?1:0;" in client
    assert "gb_v4_online_set_rom_fingerprint" in client_h
    assert "Java_org_goldenballoon_mobile_GameActivity_nativeOnlineRomFingerprint" in bridge
    assert "nativeOnlineRomFingerprint(fingerprint)" in activity
    assert "romFingerprint" in signaling and "rom_mismatch" in signaling


def test_private_room_invites_and_matchmaking_have_server_and_rom_context():
    assert "Salas privadas con código temporalmente desactivadas" not in settings
    assert '"romFingerprint",romFingerprint' in settings
    assert "preparedOnlineRoomCode=code" in settings
    assert "p2pServerUrl" in settings


def test_local_room_permission_retry_rescan_and_safe_group_cleanup():
    assert "pendingLocalAction" in activity
    assert "onRequestPermissionsResult" in activity
    assert "Concede los permisos solicitados para continuar automáticamente" in activity
    assert "scheduleWifiRescan" in local_room and "postDelayed(this,4000)" in local_room
    assert "if(ownsWifiGroup && wifi!=null && channel!=null)" in local_room
    assert "Las ROM no son idénticas" in local_room
    assert 'MobileUi.button(roomActions,"Crear sala · Wi-Fi Direct"' in settings
    assert 'MobileUi.button(roomActions,"Unirse · Wi-Fi Direct"' in settings
    assert 'MobileUi.button(roomActions,"Crear sala · Bluetooth"' in settings
    assert 'MobileUi.button(roomActions,"Entrar · Bluetooth"' in settings


def test_documentation_discloses_deploy_and_nat_limits():
    assert "no una implementación completa de ICE/TURN" in notes
    assert "servicio de señalización" in notes and "desplegarlo" in notes
    assert "CGNAT" in notes and "UPnP" in notes
    assert "android.jar" in notes


def test_real_direct_udp_packet_loopback(tmp_path):
    compiler = shutil.which("cc") or shutil.which("gcc") or shutil.which("clang")
    if not compiler:
        return
    binary = tmp_path / "test_p2p_udp_loopback"
    subprocess.run([
        compiler, "-std=c11", "-Wall", "-Wextra", "-Werror", "-Wno-unused-function",
        str(ROOT / "tests/test_v41_p2p_udp_loopback.c"), "-o", str(binary),
    ], check=True)
    subprocess.run([str(binary)], check=True)
