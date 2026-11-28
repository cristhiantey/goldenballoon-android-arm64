"""PATCH21 source contracts. Android UI, game physics and real Internet tests remain device-level."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]

def read(path):
    return (ROOT / path).read_text(encoding="utf-8")


def test_quick_match_region_and_player_changes_use_independent_input_cooldown():
    menu = read("game/src/menu.c")
    body = menu.split("static s32 gb_v4_title_multiplayer_input(void)", 1)[1].split("static s32", 1)[0]
    loop = menu.split("s32 menu_title_screen_loop(s32 updateRate)", 1)[1].split("s32 menu_", 1)[0]
    assert "sGbV4TitleMpInputCooldown" in body
    assert "gMenuDelay != 0 || sGbV4TitleMpInputCooldown > 0" in body
    assert body.count("sGbV4TitleMpInputCooldown = 6;") == 2
    assert "gMenuDelay = 6;" not in body
    assert "sGbV4TitleMpInputCooldown -= updateRate;" in loop
    assert "render_title_screen" in loop or "gMenuButtons[PLAYER_MENU] = 0;" in loop


def test_cpu_character_selector_can_return_to_native_multiplayer_menu():
    menu = read("game/src/menu.c")
    body = menu.split("if (sAndroidCpuSeatSelection &&\n        ((gMenuButtons[PLAYER_MENU] | gMenuButtons[1]) & B_BUTTON))", 1)[1].split("if (sGbV4OnlineFlow == GBV4_ONLINE_FLOW_CHARACTER)", 1)[0]
    assert "sAndroidCpuSeatSelection = FALSE;" in body
    assert "sAndroidCpuSeatControl = FALSE;" in body
    assert "charselect_free();" in body and "menu_init(MENU_TITLE);" in body
    assert "sGbV4TitleMpPage = GBV4_MP_PAGE_ROOT;" in body
    assert "sGbV4TitleMpOpen = TRUE;" in body


def test_quick_settings_jump_to_actual_native_anchor_and_footer_labels_are_clear():
    settings = read("android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java")
    assert 'nativeSettingAnchors.get("Video.MotionSmoothing")' in settings
    assert 'nativeSettingAnchors.put(e.name,settingAnchor)' in settings
    assert 'target.getLocationOnScreen(targetOnScreen)' in settings
    assert 'host.smoothScrollTo(0, Math.min(maxScroll' in settings
    assert 'MobileUi.button(footer,"Aplicar"' in settings
    assert 'MobileUi.button(footer,"Volver al juego"' in settings
    assert settings.index('Button resetRecent=') < settings.index('LinearLayout workbench=')
    exit_block=settings.split('exitLauncher=new Button(game)',1)[1].split('TextView subtitle=',1)[0]
    assert '0xfff87171' not in exit_block and '0xff451a1a' not in exit_block


def test_content_workspace_has_no_in_game_store_but_keeps_local_download_import_pages():
    settings = read("android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java")
    assert 'String[] names={"Mods","Texturas","Pistas","Legacy"};' in settings
    assert 'Tienda de mods DKR-R' not in settings
    assert 'buildModStorePanel(' not in settings
    assert 'refreshModStore()' not in settings
    assert 'installFromStore(item)' not in settings
    assert 'storeProgressLabels' not in settings and 'activeStoreItemId' not in settings
    assert 'Importar mod / paquete ZIP' in settings
    assert 'Importar pack de texturas ZIP' in settings
    assert 'Importar pista DKR-R' in settings
    assert 'desde el almacenamiento local' in settings


def test_adaptive_touch_controls_default_to_125_percent_and_use_original_vector_emblem():
    touch = read("android/app/src/main/java/org/goldenballoon/mobile/TouchControls.java")
    settings = read("android/app/src/main/java/org/goldenballoon/mobile/GameSettings.java")
    assert 'prefs.number("size",125)/100f' in touch
    assert 'prefs.put("size",125);globalScale=1.25f' in touch
    migration=touch.split('if (prefs.number("touchScaleMigrationV",0) < 1)',1)[1].split('globalScale=',1)[0]
    assert 'prefs.number("size",100) == 100' in migration and 'prefs.put("touchScaleMigrationV",1)' in migration
    assert 'for(int a=0;a<4;a++)' in touch
    assert 'drawMonkeyEmblem(c,kx,ky,kr*.72f,alpha)' in touch
    assert 'mobileSlider(touch,"Tamaño general","size",125,60,180)' in settings
    assert '0xffa78bfa' in touch
    assert '"Violeta Golden"' in settings and '"Oro suave"' in settings
    assert '"Naranja premium"' not in settings and '"Rojo"' not in settings and '"Turquesa"' not in settings


def test_wizpig_rocket_l_lifts_with_a_bounded_vertical_impulse():
    rocket = read("game/src/vehicle_rocket.c")
    assert 'if (input != NULL && (*input & L_TRIG) != 0u)' in rocket
    assert 'const f32 liftStep = 0.16f * updateRateF;' in rocket
    assert 'if (obj->y_velocity < 3.8f)' in rocket
    assert 'if (obj->y_velocity > 3.8f) obj->y_velocity = 3.8f;' in rocket
    assert 'if (onWaterTrack)' in rocket


def test_audio_limiter_true_bypass_and_identity_are_preserved():
    audio = read("platform/android/android_output.c")
    test = read("tests/test_android_output.c")
    build = read("tools/android/build_v47.sh")
    packaging = read("tools/android/package_sdk.py")
    activity = read("android/app/src/main/java/org/goldenballoon/mobile/GameActivity.java")
    assert 'if (!enabled) { gain = 1.0f; return; }' in audio
    assert 'bypassAfterLimiterOriginal' in test and 'sizeof bypassAfterLimiter' in test
    assert 'GB_VERSION_CODE="${GB_VERSION_CODE:-40736}"' in build
    assert "os.environ.get('GB_VERSION_CODE','40800')" in packaging
    assert "os.environ.get('GB_VERSION_NAME','V4.8')" in packaging
    assert 'org.goldenballoon.mobile' in activity


def test_p2p_claims_are_not_mislabeled_as_real_cross_network_validation():
    notes = read("PATCH21_NOTES.md")
    readme = read("server/p2p-signaling/README.md")
    assert 'requieren validación con dos dispositivos y redes reales' in notes
    assert 'TURN' in notes
    assert 'signaling' in readme.lower() or 'señalización' in readme.lower()
