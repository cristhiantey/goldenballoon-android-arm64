#!/usr/bin/env python3
"""Static contracts for the V4.7 hotfix patch 40705; runtime testing is still required."""
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
def read(p): return (ROOT/p).read_text(encoding="utf-8")
menu=read("game/src/menu.c")
rocket=read("game/src/vehicle_rocket.c")
settings=read("android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java")
activity=read("android/app/src/main/java/org/goldenballoon/mobile/GameActivity.java")
api=read("android/app/src/main/java/org/goldenballoon/mobile/InternetRoomApi.java")
server=read("server/p2p-signaling/server.js")
packager=read("tools/android/package_sdk.py")
build=read("tools/android/build_v47.sh")
notes=read("V4_7_PATCH_40705_NOTES.md")
# All selector lease owners must be released before select-screen asset memory.
free=menu.split("void charselect_free(void)",1)[1].split("/**",1)[0]
assert free.index("taj_visual_select_end()") < free.index("menu_assetgroup_free(gCharSelectObjectIndices)")
assert free.index("wizpig_visual_select_end()") < free.index("menu_assetgroup_free(gCharSelectObjectIndices)")
assert free.index("terry_visual_select_end()") < free.index("menu_assetgroup_free(gCharSelectObjectIndices)")
# Rocket physics still uses the water solver, but boost geometry belongs to the
# later renderer FX phase (after it resets/flips the shared frame buffers).
objects=read("game/src/objects.c")
assert "func_8000B750(obj, boostIndex, VEHICLE_ROCKET, boostFxType, 1)" not in rocket
assert "obj->interactObj == NULL" in rocket and "racer->racerIndex" in objects
assert "func_80046524(updateRate, updateRateF, obj, racer)" in rocket
assert "func_8000B750(racerObject, racer->racerIndex" in objects
assert "VEHICLE_ROCKET, rocketBoostType, 0" in objects
assert "WIZPIG: CORREDOR ACTIVADO" not in menu
assert "form = (form == WIZPIG_VISUAL_FORM_CLASSIC)" in menu
assert "savedWizpigForm == 2 ? 2 : 0" in activity
# Only quick match/create/join-by-private-code plus back are available on the native P2P page.
p2p=menu.split("case GBV4_MP_PAGE_P2P:",1)[1].split("break;",1)[0]
assert "PARTIDA RAPIDA" in p2p and "SALAS PRIVADAS CON CODIGO DESACTIVADAS" not in p2p
assert "OPCIONES DE PARTIDA" in p2p and "ENTRAR A SALA PRIVADA" not in p2p
assert "sGbV4TitleMpCursor < 2" in menu
assert 'Salas privadas con código temporalmente desactivadas' not in settings and 'roomCodeInput=' not in settings
# Cross-region queue remains global and scoring uses only allow-listed relay hosts.
assert "GET'&&url.pathname==='/v1/relays'" in server
assert "normalizeRelayLatencies" in server and "estimatedLatencyMs" in server
assert "room.queueKey" in server and "{global:true}" in server
assert "measureRelayLatencies(String base)" in api and "new InetSocketAddress(host, port)" in api
assert "measureRelayLatencies(base)" in settings
assert "GB_VERSION_CODE','40800'" in packager and "GB_VERSION_NAME','V4.8'" in packager
assert 'GB_VERSION_CODE:-40736' in build and 'GB_VERSION_CODE <= 40735' in build
assert "versionCode=40705" in notes and "versionName=V4.7" in notes
print("PASS: V4.7 patch 40705 static contracts (selector lifetime, rocket nozzle, hidden runner, P2P code flow, relay scoring, metadata).")
