from pathlib import Path
ROOT=Path(__file__).resolve().parents[2]
def read(p): return (ROOT/p).read_text(errors='replace')
settings=read('android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java')
api=read('android/app/src/main/java/org/goldenballoon/mobile/InternetRoomApi.java')
server=read('server/p2p-signaling/server.js')
build=read('tools/android/build_v44.sh')
package=read('tools/android/package_sdk.py')
assert ('P2P por Internet' in settings or 'P2P / Internet' in settings), 'current V4.7 label or legacy V4.4 label must be present'
assert 'Multijugador local' in settings
assert 'Buscar partida rápida' in settings, 'the supported Internet flow is global matchmaking'
assert 'Crear sala · LAN / hotspot sin servidor' in settings and 'Unirse · pegar código/IP LAN' in settings
assert 'Crear sala · Wi-Fi Direct' in settings and 'Crear sala · Bluetooth' in settings
assert 'Entrar a sala privada' not in settings and 'Pegar código de invitación' not in settings, 'unverified private Internet rooms must stay unavailable'
assert 'Headhut' in settings and 'goldenballoon-android-arm64.git' in settings
assert 'extractCode' in api and 'C[ÓO]DIGO' in api
assert '/v1/rooms/join' in server and '/v1/matchmaking/quick' in server
assert 'gameplay_transport_not_enabled' in server, 'the service must not claim it forwards game inputs'
assert 'GB_VERSION_CODE:-40401' in build and 'GB_VERSION_CODE' in package
assert 'GB_SIGNING_KEYSTORE' in build
print('PASS V4.4 signaling UI, local/online separation, code parsing, deployable service, version/signing guard')
