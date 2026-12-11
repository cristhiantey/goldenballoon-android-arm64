#!/usr/bin/env python3
"""Static checks for the Golden Balloon Android V4.6 feature patch."""
from pathlib import Path
import re
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
settings = (ROOT / "android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java").read_text()
activity = (ROOT / "android/app/src/main/java/org/goldenballoon/mobile/GameActivity.java").read_text()
menu = (ROOT / "game/src/menu.c").read_text()
bridge = (ROOT / "platform/android/android_bridge.c").read_text()
notes = (ROOT / "V4_6_UPDATE_NOTES.md").read_text()

# Main UI: centered bounded dialog, iconography, tabs, and the two current footer actions.
assert '"V4.9"' in settings
assert 'w.setGravity(Gravity.CENTER)' in settings
assert 'MobileUi.dp(game,1120)' in settings
assert 'MobileUi.button(footer,"Aplicar"' in settings
assert 'MobileUi.button(footer,"Volver al juego"' in settings
assert 'exitLauncher=new Button(game)' in settings
assert 'ic_exit_launcher' in settings
assert 'MobileUi.button(footer,"Salir al launcher"' not in settings
assert 'sidebarScroll=new ScrollView(game)' in settings
assert 'tab.animate().scaleX' in settings
assert 'controllerLiveStatus' in settings and 'L1' in settings and 'R1' in settings
assert 'Salas privadas con código temporalmente desactivadas' not in settings
assert 'openRoomButton' in settings and 'preparedOnlineRoomCode' in settings
assert 'No hay una partida rápida confirmada para iniciar' in settings
assert '"Trucos"' in settings and '"P2P / Internet"' in settings  # Parche V4.9: la pestaña vuelve solo con el interruptor de visibilidad
assert 'Servidor personalizado · opciones avanzadas' in settings
assert 'new ProgressBar(game)' in settings and 'handler.postDelayed(this,360)' in settings

# The UI wires a safe subset of native retail cheat flags through JNI/thread handoff.
for cheat_id in (0, 1, 2, 4, 5, 6, 7, 8, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25):
    assert re.search(rf'case\s+{cheat_id}\s*:', bridge), f"JNI cheat {cheat_id} missing"
assert 'mdkr_android_native_magic_cheats(set_mask, clear_mask)' in bridge
assert 'if (gb_v4_online_enabled() || gb_v41_p2p_enabled()) return 0;' in menu
assert 'ROCKETFUEL' in settings and 'no es vuelo libre' in settings
assert 'Taj, Wizpig y Terry' in settings
assert 'T.T.' in settings and 'Drumstick' in settings
assert 'WIZPIGROCKET' in settings

# Native fallback opens the actual native room browser; it does not fake a match.
assert 'snap.p2p_mode && !gb_v4_online_private_code_active()' in menu
assert 'menu_init(MENU_V4_ONLINE_ROOMS)' in menu
assert 'NO HAY SALAS PUBLICAS EN EL RELAY ACTUAL' in menu
assert 'Android VectorDrawable' in notes

# Android VectorDrawable XML and source SVG masters are valid XML and complete.
vector_dir = ROOT / 'android/app/src/main/res/drawable'
svg_dir = ROOT / 'android/app/src/main/assets/ui/icons'
xml_vectors = sorted(vector_dir.glob('ic_*.xml'))
svgs = sorted(svg_dir.glob('*.svg'))
assert len(xml_vectors) >= 9, f"Expected >=9 vector drawables, found {len(xml_vectors)}"
assert len(svgs) >= 9, f"Expected >=9 SVG masters, found {len(svgs)}"
for file in xml_vectors + svgs:
    ET.parse(file)

# UI source contains no emoji glyphs in the navigation/settings implementation.
assert not re.search(r'[\U0001F300-\U0001FAFF]', settings), 'Emoji glyph remains in GameSettings.java'

assert (ROOT / "V4_7_UPDATE_NOTES.md").is_file()
print(f'PASS: V4.7 UI/P2P/tricks static checks; parsed {len(xml_vectors)} VectorDrawables and {len(svgs)} SVGs.')
print('LIMITATION: Android Gradle build and in-device WAN validation require Android SDK/NDK and real relay tests.')
