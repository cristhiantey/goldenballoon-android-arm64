#!/usr/bin/env python3
from pathlib import Path
import subprocess, tempfile
ROOT=Path(__file__).resolve().parents[2]

def read(p): return (ROOT/p).read_text(errors='replace')
def require(cond,msg):
    if not cond: raise AssertionError(msg)

cmake=read('CMakeLists.txt')
menu=read('game/src/menu.c')
client=read('platform/android/v4_online_client.c')
header=read('platform/android/v4_online_client.h')
activity=read('android/app/src/main/java/org/goldenballoon/mobile/GameActivity.java')
settings=read('android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java')
joypad=read('game/src/joypad.c')
thread3=read('game/src/thread3_main.c')
sdl=read('platform/platform_sdl_min.c')
output=read('platform/android/android_output.c')

# V3.2 local/CPU foundation must remain.
require('platform/android/android_native_match.c' in cmake, 'se perdió android_native_match.c de V3.2')
require((ROOT/'android/app/src/main/java/org/goldenballoon/mobile/NativeRoom.java').exists(), 'se perdió NativeRoom.java')
require('mdkr_android_native_match_capture_local_pad' in joypad, 'se perdió captura local V3.2')
require('mdkr_android_native_match_apply_pending' in thread3 and 'mdkr_android_native_match_menu_frame' in thread3, 'se perdió sincronización local V3.2')
require('JUGAR CONTRA CPU' in menu and 'MULTIJUGADOR LOCAL' in menu, 'se perdió CPU/local del menú V3.2')


# Native multiplayer is opt-in: title must remain retail-like until enabled from Gold UI.
bridge=read('platform/android/android_bridge.c')
require('multiplayer_menu_enabled = 1' in bridge and 'nativeMultiplayerConfig' in bridge, 'falta master switch nativo por defecto ON (V4.9: el menú nace visible)')
require('nativeMultiplayerConfig(prefs.flag("multiplayerEnabled", true))' in activity, 'el menú nativo debe seguir a las opciones: activado por defecto, oculto si el jugador lo desactiva (parche V4.9)')
require('Habilitar menú multijugador nativo' in settings, 'falta switch master en la pestaña Multijugador')
require('gb_v4_title_sync_multiplayer_visibility' in menu and 'gTitleMenuStrings[2] = enabled ? "MULTIJUGADOR" : NULL' in menu, 'título no oculta/muestra MULTIJUGADOR dinámicamente')
require('lastOption = mdkr_android_multiplayer_menu_enabled() ? 2 : 1' in menu, 'cursor del título aún alcanza la opción oculta')

# CPU/Local/Online transitions must be driven by explicit launch state, not title cursor index.
require('if (sGbV4TitleMpPendingLaunch != GBV4_MP_LAUNCH_NONE)' in menu, 'lanzamiento sigue dependiendo del cursor del título')
require('sGbV4TitleMpPendingLaunch = GBV4_MP_LAUNCH_LOCAL' in menu, 'invitado local no arma transición explícita')
require('if (gTitleScreenCurrentOption == 2) {\n            extern int mdkr_android_native_match_connected' not in menu, 'queda el bloqueo antiguo por gTitleScreenCurrentOption==2')

# Native requested V4 flow: title -> online -> character -> server -> native track/vehicle -> lobby.
require('gTitleMenuStrings[2] = enabled ? "MULTIJUGADOR" : NULL' in menu, 'MULTIJUGADOR no está controlado por el opt-in nativo')
for marker in ['GBV4_ONLINE_FLOW_CHARACTER','GBV4_ONLINE_FLOW_SERVER','GBV4_ONLINE_FLOW_ROOMS','GBV4_ONLINE_FLOW_TRACK','GBV4_ONLINE_FLOW_LOBBY',
               'MENU_CHARACTER_SELECT','MENU_V4_ONLINE_SERVERS','MENU_V4_ONLINE_ROOMS','MENU_TRACK_SELECT','MENU_V4_ONLINE_LOBBY']:
    require(marker in menu, f'falta etapa nativa {marker}')
require('sGbV4OnlineVehicleId = gPlayerSelectVehicle[PLAYER_ONE]' in menu, 'vehículo nativo no llega al lobby online')
require('B VOLVER A SELECCION DE PERSONAJE' in menu and 'gb_v4_online_restore_character_menu' in menu, 'falta volver desde el flujo P2P al selector nativo')
require('gCharselectStatus[0] = CHARSELECT_STATUS_UNCONFIRMED' in menu, 'B no puede desconfirmar personaje')
require('menu_input();' in menu, 'menús V4 no usan entrada nativa mando/HUD')
server_loop=menu[menu.index('static s32 gb_v4_online_server_menu_loop(s32 updateRate) {'):menu.index('static void gb_v4_online_rooms_menu_init')]
require('L CREAR SALA' not in server_loop and 'SERVIDOR NO DISPONIBLE' not in server_loop, 'la pantalla de sesión nativa aún ofrece selección manual de servidor')
require('NO HAY SALA P2P ACTIVA' in menu and 'CREA O BUSCA UNA SALA EN EL PANEL P2P' in menu, 'el flujo nativo todavía cae en navegador de servidores')
require('Entrar a sala privada (código de 4 caracteres)' not in settings and 'Pegar código de invitación' not in settings, 'las salas privadas no verificadas deben seguir desactivadas')
require('Unirse · pegar código/IP LAN' in settings and 'InternetRoomApi.post(base,"/v1/matchmaking/quick"' in settings, 'el flujo admitido es matchmaking global y LAN explícita')
require('snap.rooms[0].id' not in menu, 'todavía existe auto-join a la primera sala')
require('SI NO HAY SALA, SE CREA AUTOMATICAMENTE' not in menu, 'todavía existe creación automática al fallar búsqueda')

# Server browser and local smart heuristic.
require('P2P DIRECTO / INTERNET' in menu and 'NO HAY SALA P2P ACTIVA' in menu and 'CREA O BUSCA UNA SALA EN EL PANEL P2P' in menu, 'el menú nativo todavía promueve selección manual de servidores')
for host in ['jpa36a7.glddns.com','pspbrasil.duckdns.org','brazil-01.sprawl-relay.link','ntarena.duckdns.org',
             'relay-usa.arenaanywhere.site','psi-hate.com','psp.mgn.pub']:
    require(host in client, f'falta relay público {host}')
require('score=ping+(jitter*2)+(loss*4)' in client.replace(' ',''), 'heurística ping+jitter+pérdida no está activa')
require('P2P directo · Internet' in settings and 'Buscar partida rápida' in settings and 'p2pServerUrl' in settings and 'p2pPlayerCount' in settings and 'Crear sala privada' not in settings, 'Configuración P2P: búsqueda global disponible y salas privadas no verificadas desactivadas')
require('server/p2p-signaling/server.js' in read('server/p2p-signaling/Dockerfile') and 'server/p2p-signaling/package.json' in read('server/p2p-signaling/Dockerfile'), 'Dockerfile no funciona con el contexto de repositorio de Render')
require('Copiar código de la sala LAN' in settings and 'Unirse · pegar código/IP LAN' in settings and 'Pegar código de invitación' not in settings, 'el intercambio de códigos debe estar limitado a LAN; no se expone invitación privada no verificada')
require('Multijugador local · dispositivos cercanos' in settings and 'Wi-Fi Direct' in settings and 'Bluetooth' in settings, 'P2P Internet no está separado de multijugador local')
require('nativeOnlineExpectedPlayers' in activity and 'nativeRequestP2pLaunch' in activity, 'falta vincular capacidad y arranque P2P con menú nativo')
require('nativeLocalBosses(prefs.flag("localBossesEnabled", false))' in activity and 'prefs.flag("localBossesEnabled", false) ? "1" : "0"' in settings, 'trucos no están desactivados por defecto al instalar/actualizar')
require('An Internet room is session-scoped' in activity and 'nativeOnlineConfig(false' in activity, 'una sesión P2P antigua podría reconectarse sola tras reiniciar')
require('nativeOnlineConfig' in activity and 'onlineEnabled' in activity, 'preferencias Online no llegan al motor')

# Online must reuse the V3.2 native one-engine-per-phone path, not split-screen.
native=read('platform/android/android_native_match.c')
require('launch.local_slot_mask=launch.viewport_slot_mask' in native, 'Online/Local no conservan un viewport local por teléfono')
require('mdkr_android_native_match_online_request' in native, 'falta arranque WAN sobre SessionBridge')
require('mdkr_android_native_match_online_accept' in native, 'falta entrada WAN al MatchTransport nativo')
require('mdkr_android_native_match_online_next_input' in native, 'falta salida de ticks nativos al relay')
require('mdkr_android_native_match_online_request' in menu and 'SINCRONIZANDO MOTORES' in menu, 'el lobby no arranca la sesión nativa')
require('gb_v4_prepare_online_race' in menu and 'gNumberOfActivePlayers = players' not in menu[menu.index('static s32 gb_v4_prepare_online_race'):menu.index('static s32 gb_v4_title_multiplayer_input')], 'Online todavía prepara split-screen retail')
require('nativeOnlineMatch ? -1 : gb_v4_online_local_slot()' in sdl, 'el remapeo split-screen no se desactiva en modo nativo')
require('mdkr_android_native_match_online_active()' in client and 'mdkr_android_native_match_online_accept' in client, 'relay no alimenta MatchTransport')
require('probe_server_worker' in client and '300' in client and 'First compatible result is published immediately' in client, 'medición rápida/paralela AUTO no está activa')
require('should_probe = enabled && s_smart_match' in client, 'P2P conectado a relay asignado todavía dispara un sondeo de todos los relays')


# Disconnect resilience + render/network decoupling.
require('GB_WIRE_DROP' in client and 'schedule_drop_locked' in client, 'falta takeover seguro al desconectar un jugador')
require('mdkr_android_native_match_online_drop_propose' in native and 'mdkr_android_native_match_online_drop_apply' in native, 'falta decisión determinista de takeover')
require('WAN must never pace the renderer' in native, 'Online todavía puede bloquear el tick esperando la red')
require('nativeOnlineNotice' in activity, 'falta aviso visible de desconexión')
require('startMenuPump()' in read('android/app/src/main/java/org/goldenballoon/mobile/NativeRoom.java'), 'el handshake local todavía depende del telemetry/UI')
require('SINCRONIZANDO J1 / J2' in menu and 'gb_v4_native_match_wait_render' in menu, 'falta frame visible durante preparación local')
require('if (!launchReady)' in menu and 'SINCRONIZANDO DATOS DE CARRERA' in menu, 'Online todavía puede fundir a negro antes de tener roster de lanzamiento')
require('Consuming the signal with a NULL descriptor' in thread3 and 'transition_end();' in thread3, 'falta recuperación de launch sin descriptor')
require('TCP_NODELAY' in client, 'faltan sockets de baja latencia')

# Be explicit about current engine limit: six-seat lobby but four simultaneous human control ports.
require('GB_V4_ONLINE_MAX_PLAYERS 6' in header, 'lobby no conserva 6 plazas')
require('GB_V4_ONLINE_RACE_PLAYERS 4' in header, 'debe documentarse límite real de controles humanos')
require('member_count > GB_V4_ONLINE_RACE_PLAYERS' in menu, 'Start no protege contra más controles que el motor soporta')


# V4.0 final performance/UX checks.
objects=read('game/src/objects.c')
gameui=read('game/src/game_ui.c')
touch=read('android/app/src/main/java/org/goldenballoon/mobile/TouchControls.java')
updater=read('android/app/src/main/java/org/goldenballoon/mobile/UpdateManager.java')
policy=read('android/app/src/main/java/org/goldenballoon/mobile/ReleasePolicy.java')
package_sdk=read('tools/android/package_sdk.py')
require('GB_WIRE_INPUT_BATCH' in client and 'GBV400004' in client, 'falta batch de inputs/protocolo V4')
require('online_lookahead_ticks' in native and 'WAN must never pace the renderer' in native, 'falta input delay WAN adaptativo')
require('bot_count' in header and 'gb_v4_online_set_bot_count' in menu and 'mdkr_android_native_match_online_bot_count' in objects, 'bots online no están integrados')
require('NOMBRES: %s' in menu and 'gb_v4_online_set_show_names' in menu and 'hud_render_v4_online_names' in gameui, 'nombres online sincronizados incompletos')
require('m->id==cached.self_id' in gameui, 'el HUD debe ocultar el nombre propio')
require('Personalización de controles' in settings and 'Crear HUD nuevo desde cero' in settings, 'falta personalización HUD')
require('version",4' in touch.replace(' ',''), 'perfil HUD V4 no está activo')
require('hudElementScale' in touch and 'hudElementOpacity' in touch, 'faltan tamaño/opacidad individual')
require('Guardado rápido' in settings and (ROOT/'android/app/src/main/java/org/goldenballoon/mobile/SaveDataManager.java').exists(), 'falta guardado rápido/save data')
require('releaseCanBeNew' in policy and 'pendingReleaseId' in updater, 'Update no detecta nuevas Releases por identidad')
require('GB_VERSION_CODE' in package_sdk and 'GB_SIGNING_KEYSTORE' in package_sdk, 'empaquetado de actualización no exige versionCode/firma estables')
require('40601' in read('tools/android/build_v46.sh') and "os.environ.get('GB_VERSION_CODE','40900')" in package_sdk and "os.environ.get('GB_VERSION_NAME','V4.9')" in package_sdk, 'las ramas V4.6/V4.9 no conservan códigos de versión incrementales')
require('AUTO · Global / todas las regiones' in settings and 'p2pRegion' in settings, 'falta preferencia de relay global/automática')

with tempfile.TemporaryDirectory() as td:
    out=Path(td)/'v4.o'
    subprocess.run(['cc','-std=c11','-Wall','-Wextra','-Werror','-DGB_V4_ONLINE_HOST_TEST','-D_DEFAULT_SOURCE',
                    '-I'+str(ROOT/'platform/android'),'-c',str(ROOT/'platform/android/v4_online_client.c'),'-o',str(out),'-pthread'],check=True)

import shutil as _shutil
if _shutil.which('clang'):
 subprocess.run(['clang','-std=gnu11','-fsyntax-only','-include','math.h','-include','string.h','-Wno-everything',
     '-D__ANDROID__','-DNATIVE_PORT=1','-DVERSION_us_v80','-D_LANGUAGE_C','-DMODERN_CC','-DNON_MATCHING=1','-DAVOID_UB=1','-DF3DDKR_GBI','-D_FINALROM','-DSDL_MAIN_HANDLED',
     '-I'+str(ROOT/'game'),'-I'+str(ROOT/'game/src'),'-I'+str(ROOT/'game/include'),'-I'+str(ROOT/'game/include/libc'),'-I'+str(ROOT/'game/include/PR'),'-I'+str(ROOT/'game/include/sys'),'-I'+str(ROOT/'game/libultra'),'-I'+str(ROOT/'game/libultra/src/audio'),'-I'+str(ROOT/'platform'),'-I'+str(ROOT/'platform/fast3d'),'-I'+str(ROOT/'platform/fast3d_shim'),'-I'+str(ROOT/'lib/glad/include'),'-I'+str(ROOT/'lib/stb'),'-I'+str(ROOT/'lib/miniz'),'-I'+str(ROOT/'lib/dr_libs'),
     str(ROOT/'game/src/menu.c')],check=True)
print('PASS V4.0 native online flow integration checks')
