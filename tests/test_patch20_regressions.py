"""Cumulative source contracts for V4.7.1 PATCH21; not substitutes for Android/device testing."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]

def read(path):
    return (ROOT / path).read_text(encoding="utf-8")


def test_native_multiplayer_overlay_consumes_player_one_input_before_retail_menu():
    menu = read("game/src/menu.c")
    body = menu.split("if (sGbV4TitleMpOpen) {", 1)[1].split("if (onlineRacePlayers > 0) return onlineRacePlayers;", 1)[0]
    assert "gb_v4_title_multiplayer_input()" in body
    assert "gMenuButtons[PLAYER_MENU] = 0;" in body
    assert "gMenuStickX[PLAYER_MENU] = 0;" in body
    assert "gMenuStickY[PLAYER_MENU] = 0;" in body


def test_lobby_music_uses_native_lobby_theme_and_quickstart_preserves_title_audio():
    menu = read("game/src/menu.c")
    launcher = read("android/app/src/main/java/org/goldenballoon/mobile/LauncherActivity.java")
    assert "music_play(SEQUENCE_MAIN_LOBBY_AREA)" in menu
    assert "sGbQuickStartBoot ? SEQUENCE_TITLE_THEME : SEQUENCE_NONE2" in menu
    assert 'quickStart.setText("Inicio rápido · omitir logos y conservar música del título")' in launcher
    settings = read("android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java")
    assert 'quickStart.setText("Inicio rápido · omitir logos")' not in settings


def test_rocket_form_stays_visible_medium_sized_and_selection_track_does_not_restart():
    rocket = read("game/src/vehicle_rocket.c")
    visual = read("game/src/wizpig_visual.c")
    menu = read("game/src/menu.c")
    assert "racer->transparency = 255;" in rocket
    assert "WIZPIG_ROCKET_SCALE 0.275f" in visual
    assert "sWizpigForm == WIZPIG_VISUAL_FORM_ROCKET" in visual
    assert "sRocketSelectMusicTicks" not in visual
    assert "music_play(SEQUENCE_CHOOSE_YOUR_RACER);" not in visual.split("void wizpig_visual_set_form", 1)[1].split("void wizpig_visual_tick", 1)[0]
    assert "requestedBonus != selectorHasBonus" in menu
    assert "charselect_free();\n            menu_init(MENU_CHARACTER_SELECT);" in menu


def test_character_selector_fullscreen_reset_and_bonus_roster_refresh_are_engine_native():
    menu = read("game/src/menu.c")
    assert "Character select is a full-screen menu in both local and online" in menu
    assert "viewport_menu_set(i, 0, 0, SCREEN_WIDTH, SCREEN_HEIGHT);" in menu
    assert "menu_init(MENU_CHARACTER_SELECT);" in menu


def test_settings_tabs_dirty_footer_reset_buttons_and_data_protection():
    settings = read("android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java")
    catalog = read("android/app/src/main/java/org/goldenballoon/mobile/SettingsCatalog.java")
    assert '"FPS / interpolación"' in settings
    assert '"Resolución"' in settings
    assert '"Pantalla/"' in settings
    assert "refreshNativeChangeActions()" in settings
    assert "applyFooter.setVisibility(visible?View.VISIBLE:View.GONE)" in settings
    assert '"Descartar cambios"' in settings
    assert '"Restablecer ajustes"' in settings
    assert '"Aplicar"' in settings and '"Volver al juego"' in settings
    assert settings.index('Button resetRecent=') < settings.index('LinearLayout workbench=')
    assert "No se borran Save Data, progreso, ROM, paquetes instalados ni partidas guardadas" in settings
    assert '"FPS e interpolación"' in catalog
    assert '"Resolución y renderizado"' in catalog
    assert '"Imagen"' in catalog


def test_launcher_has_quickstart_and_no_direct_import_mod_shortcut_or_stale_room_notice():
    launcher = read("android/app/src/main/java/org/goldenballoon/mobile/LauncherActivity.java")
    settings = read("android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java")
    activity = read("android/app/src/main/java/org/goldenballoon/mobile/GameActivity.java")
    assert "Inicio rápido · omitir logos y conservar música del título" in launcher
    assert 'add(actions,"IMPORTAR MOD / TEXTURAS ZIP"' not in launcher
    assert 'Salas privadas con código temporalmente desactivadas' not in settings
    assert 'Salas privadas con código no disponibles en PATCH19' not in activity
    assert 'PATCH29 · ROM US 1.0 · XDELTA POR BASE · MOTORES US 1.0/1.1' in launcher


def test_patch21_release_identity_and_cumulative_history_exist():
    build = read("tools/android/build_v47.sh")
    packager = read("tools/android/package_sdk.py")
    assert 'GB_VERSION_CODE="${GB_VERSION_CODE:-40736}"' in build
    assert "GB_VERSION_CODE must be numeric and greater than 40735" in build
    assert "os.environ.get('GB_VERSION_CODE','40900')" in packager
    assert "int(version_code) <= 40899" in packager
    history = read("PATCH_HISTORY.md")
    assert "PATCH18" in history and "PATCH19" in history and "PATCH20" in history and "PATCH21" in history

def test_settings_quick_tab_scroll_uses_viewparent_with_safe_scrollview_cast():
    settings = read("android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java")
    body = settings.split("private void scrollToSettingsGroup(View target)", 1)[1].split("private boolean hasNativeChanges()", 1)[0]
    assert "ViewParent parent = page.getParent();" in body
    assert "if (!(parent instanceof ScrollView)) return;" in body
    assert "ScrollView host = (ScrollView) parent;" in body
    assert "View host=pages.get(\"Pantalla\").getParent();" not in settings

