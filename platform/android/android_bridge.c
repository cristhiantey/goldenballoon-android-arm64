#include "android_diagnostics.h"
/* Android entry, strict ROM validation and atomic UI->engine input. */
#include <jni.h>
#include <SDL.h>
#include <SDL_system.h>
#include <stdatomic.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <unistd.h>
#include <sys/stat.h>
#include "android_bridge.h"
#include "android_output.h"
#include "v4_online_client.h"
#include "rom_validation.h"
#include "video_config.h"
#include "display_config.h"
#include "tracks.h"
#include "../../game/src/taj_mod.h"
#include "../../game/src/wizpig_visual.h"
#include "../../game/src/terry_visual.h"
#include <pthread.h>
#include <string.h>
#include <math.h>

extern int mdkr_android_native_match_online_active(void);

static pthread_mutex_t boot_lock = PTHREAD_MUTEX_INITIALIZER;
static char boot_message[512] = "Cargando motor";
static int boot_percent = 50;
static _Atomic int boot_tier;
static _Atomic int auto_enabled,auto_fps=30,auto_dirty;
static _Atomic int pending_p2p_launch_request;
static pthread_mutex_t native_quick_match_lock = PTHREAD_MUTEX_INITIALIZER;
static int native_quick_match_state;
static int native_quick_match_seconds = 60;
static int native_quick_match_players = 1;
static int native_quick_match_max_players = 2;
static int native_quick_match_setting_players = 2;
static int native_quick_match_setting_region;
static char native_quick_match_message[192] = "LISTO PARA BUSCAR";
static _Atomic float auto_scale=1.0f;
JNIEXPORT void JNICALL Java_org_goldenballoon_mobile_GameActivity_nativeBootGles(JNIEnv *env,jclass cls,jint minor,jint depth){
    (void)env;(void)cls;char text[16];snprintf(text,sizeof(text),"%d",minor>=0&&minor<=2?minor:0);setenv("GB_GLES_MINOR",text,1);
    snprintf(text,sizeof(text),"%d",depth==24?24:16);setenv("GB_GLES_DEPTH",text,1);
}
JNIEXPORT void JNICALL Java_org_goldenballoon_mobile_GameActivity_nativeAutoPerformance(JNIEnv *env,jclass cls,jboolean enabled,jint fps,jfloat scale){
    (void)env;(void)cls;atomic_store(&auto_enabled,enabled!=JNI_FALSE);
    atomic_store(&auto_fps,fps>=20&&fps<=240?fps:30);atomic_store(&auto_scale,isfinite(scale)&&scale>=.5f&&scale<=1?scale:1);
    atomic_store(&auto_dirty,1);
}
static void auto_apply(void){
    if(!atomic_load(&auto_enabled))return;
    char rate[16],scale[24];int fps=atomic_load(&auto_fps);snprintf(rate,sizeof(rate),"%d",fps);snprintf(scale,sizeof(scale),"%.4f",(double)atomic_load(&auto_scale));
    const MdkrVideoRuntimeChange changes[]={{MDKR_VIDEO_FRAME_LIMIT,rate},{MDKR_VIDEO_RENDER_SCALE,scale},{MDKR_VIDEO_MOTION_SMOOTHING,fps>30?"interpolate":"off"}};
    gb_android_log("Automatic presentation FPS=%d scale=%s result=%d",fps,scale,mdkr_video_config_runtime_set_many(changes,3));
}
void gb_android_stage(const char *message) {
    int p = 0;
    if (strstr(message,"native entry")) p=52;
    else if (strstr(message,"Loading ROM")) p=56;
    else if (strstr(message,"ROM validated")) p=60;
    else if (strstr(message,"SDL initialized")) p=64;
    else if (strstr(message,"Creating EGL")) p=68;
    else if (strstr(message,"GLES version selected")) p=72;
    else if (strstr(message,"Initializing Fast3D")) p=78;
    else if (strstr(message,"Renderer initialized")) p=82;
    else if (strstr(message,"Allocating arena")) p=85;
    else if (strstr(message,"Arena allocated")) p=87;
    else if (strstr(message,"Starting game loop")) p=90;
    else if (strstr(message,"Creating framebuffer")) p=92;
    else if (strstr(message,"Compiling shaders")) p=94;
    if (!p) return;
    pthread_mutex_lock(&boot_lock);
    if (p > boot_percent) boot_percent=p;
    snprintf(boot_message,sizeof(boot_message),"%s",message);
    pthread_mutex_unlock(&boot_lock);
}
JNIEXPORT jstring JNICALL Java_org_goldenballoon_mobile_GameActivity_nativeBootState(JNIEnv *env,jclass cls) {
    (void)cls;char result[560];pthread_mutex_lock(&boot_lock);
    snprintf(result,sizeof(result),"%d|%s",boot_percent,boot_message);
    pthread_mutex_unlock(&boot_lock);return (*env)->NewStringUTF(env,result);
}
JNIEXPORT void JNICALL Java_org_goldenballoon_mobile_GameActivity_nativeBootTier(JNIEnv *env,jclass cls,jint tier) {
    (void)env;(void)cls;atomic_store(&boot_tier,tier);
}
void mdkr_android_compat_apply(void) {
    int tier=atomic_load(&boot_tier);if(tier<1&&!atomic_load(&auto_enabled))return;
    const MdkrVideoRuntimeChange changes[]={
        {MDKR_VIDEO_RENDER_SCALE,tier>=2?"0.5":tier==1?"0.75":"1"},{MDKR_VIDEO_MSAA,"0"},
        {MDKR_VIDEO_ANISOTROPY,"1"},{MDKR_VIDEO_REMASTER_FX,"0"},
        {MDKR_VIDEO_WORLD_SHADOWS,"off"},{MDKR_VIDEO_FRAME_LIMIT,"30"}
    };
    int result=mdkr_video_config_runtime_set_many(changes,sizeof(changes)/sizeof(changes[0]));
    gb_android_log("Compatibility profile tier=%d result=%d",tier,result);auto_apply();atomic_store(&auto_dirty,0);
}

/* Java owns widgets; ONLY the engine's safe frame boundary owns runtime setters.
 * One acknowledged transaction prevents stale sliders from silently overwriting. */
static pthread_mutex_t settings_lock = PTHREAD_MUTEX_INITIALIZER;
static char snapshot[32768];
static char pending_values[MDKR_VIDEO_KEY_COUNT][MDKR_VIDEO_STRING_MAX];
static MdkrVideoRuntimeChange pending[MDKR_VIDEO_KEY_COUNT];
static int pending_count;
static int pending_room_graphics;
static char room_values[4][MDKR_VIDEO_STRING_MAX];
static _Atomic int room_graphics_result = MDKR_VIDEO_RUNTIME_UNAVAILABLE;
static _Atomic int apply_result = MDKR_VIDEO_RUNTIME_UNAVAILABLE;
static _Atomic int automatic_fit = 1;
static _Atomic int local_viewports = 1;
static _Atomic int multiplayer_menu_enabled = 1; /* V4.9: visible por defecto; antes nacía oculto y solo un ajuste de la interfaz Java lo activaba. */
static _Atomic int pending_local_bosses = -1;
/* 0=no request, 1=enable, 2=disable. A single guarded desired-state array
 * prevents a fast on/off/on sequence from splitting across two atomic masks. */
static pthread_mutex_t pending_magic_lock = PTHREAD_MUTEX_INITIALIZER;
static uint8_t pending_magic_state[29];
static _Atomic int pending_wizpig_form = -1;
static _Atomic int pending_terry_form = -1;
static _Atomic int pending_racer_forms_enabled = -1;
static _Atomic int requested_racer_forms_enabled = 0;
int mdkr_android_multiplayer_menu_enabled(void) { return atomic_load(&multiplayer_menu_enabled); }
JNIEXPORT void JNICALL Java_org_goldenballoon_mobile_GameActivity_nativeMultiplayerConfig(
    JNIEnv *env, jclass cls, jboolean enabled) {
    (void)env; (void)cls;
    atomic_store(&multiplayer_menu_enabled, enabled != JNI_FALSE);
}
JNIEXPORT jint JNICALL Java_org_goldenballoon_mobile_GameActivity_nativeLocalViewports(JNIEnv *env, jclass cls) {
    (void)env; (void)cls; return atomic_load(&local_viewports);
}
JNIEXPORT void JNICALL Java_org_goldenballoon_mobile_GameActivity_nativeAutoFit(JNIEnv *env, jclass cls, jboolean enabled) {
    (void)env; (void)cls; atomic_store(&automatic_fit, enabled != JNI_FALSE);
}
void mdkr_android_settings_pump(void) {
    if(atomic_exchange(&auto_dirty,0))auto_apply();
    {
        int bosses = atomic_exchange(&pending_local_bosses, -1);
        int formsEnabled = atomic_exchange_explicit(&pending_racer_forms_enabled, -1, memory_order_acq_rel);
        int form;
        if (formsEnabled >= 0) {
            wizpig_visual_set_forms_enabled(formsEnabled != 0);
            if (!formsEnabled) {
                wizpig_visual_set_form(WIZPIG_VISUAL_FORM_CLASSIC);
                terry_visual_set_form(TERRY_VISUAL_FORM_AUTO);
                atomic_store_explicit(&pending_wizpig_form, -1, memory_order_release);
                atomic_store_explicit(&pending_terry_form, -1, memory_order_release);
            }
            gb_android_log("Native racer form selector enabled=%d", formsEnabled);
        }
        form = atomic_exchange_explicit(&pending_wizpig_form, -1, memory_order_acq_rel);
        if (form >= 0 && form < WIZPIG_VISUAL_FORM_COUNT) {
            wizpig_visual_set_form(form);
            gb_android_log("Wizpig visual/vehicle form=%d", form);
        }
        form = atomic_exchange_explicit(&pending_terry_form, -1, memory_order_acq_rel);
        if (form >= 0 && form < TERRY_VISUAL_FORM_COUNT) {
            terry_visual_set_form(form);
            gb_android_log("Terry visual form=%d", form);
        }
        if (bosses >= 0) {
            /* Keep the Android preference and the native menu's source of truth
             * in sync. Title/options return paths re-read Content.BonusRacers
             * from video_config; previously only the temporary roster gate was
             * changed here, so the native title silently hid the extra racers
             * after leaving a race. This runs from the engine-owned safe pump. */
            MdkrVideoRuntimeResult rosterConfigResult =
                mdkr_video_config_runtime_set(MDKR_CONTENT_BONUS_RACERS,
                                              bosses ? "1" : "0");
            int rosterAllowed =
                mdkr_video_config_current()->values[MDKR_CONTENT_BONUS_RACERS].number != 0.0f;
            mod_racer_set_bonus_roster_allowed(rosterAllowed);
            if (rosterAllowed) {
                /* Explicit local cheat: unlock the two boss racers and Taj in
                 * the mod sidecar. Native online entry temporarily masks them. */
                (void)mod_racer_unlock_from_adventure_progress(MOD_RACER_TAJ, TAJ_MOD_COMPLETED_CHALLENGES);
                (void)mod_racer_unlock_from_adventure_progress(MOD_RACER_WIZPIG, WIZPIG_MOD_COMPLETED_BOSSES);
                (void)mod_racer_unlock_from_adventure_progress(MOD_RACER_TERRY, TERRY_MOD_COMPLETED_BOSSES);
                mod_racer_set_enabled(MOD_RACER_TAJ, 1);
                mod_racer_set_enabled(MOD_RACER_WIZPIG, 1);
                mod_racer_set_enabled(MOD_RACER_TERRY, 1);
            }
            gb_android_log("Local boss/bonus roster requested=%d actual=%d configResult=%d",
                           bosses, rosterAllowed, (int)rosterConfigResult);
        }
    }
    {
        uint32_t set_mask = 0;
        uint32_t clear_mask = 0;
        unsigned id;
        pthread_mutex_lock(&pending_magic_lock);
        for (id = 0; id < 29; ++id) {
            uint8_t desired = pending_magic_state[id];
            if (desired == 1) set_mask |= UINT32_C(1) << id;
            else if (desired == 2) clear_mask |= UINT32_C(1) << id;
            pending_magic_state[id] = 0;
        }
        pthread_mutex_unlock(&pending_magic_lock);
        if (set_mask || clear_mask) {
            int result = mdkr_android_native_magic_cheats(set_mask, clear_mask);
            gb_android_log("Native Magic Codes transaction set=%08x clear=%08x result=%d",
                           set_mask, clear_mask, result);
        }
    }
    atomic_store(&local_viewports, scene_visibility_viewport_count());
    mdkr_display_set_android_auto_fit(atomic_load(&automatic_fit));
    pthread_mutex_lock(&settings_lock);
    if (pending_count) {
        atomic_store(&apply_result, mdkr_video_config_runtime_set_many(pending, pending_count));
        pending_count = 0;
    }
    if (pending_room_graphics) {
        if (pending_room_graphics == 2) {
            mdkr_video_config_runtime_room_graphics_reset();
            atomic_store(&room_graphics_result,MDKR_VIDEO_RUNTIME_LIVE);
        } else {
            const MdkrVideoRuntimeChange room_changes[4] = {
                {MDKR_VIDEO_RENDER_SCALE,room_values[0]},
                {MDKR_VIDEO_FRAME_LIMIT,room_values[1]},
                {MDKR_VIDEO_WORLD_SHADOWS,room_values[2]},
                {MDKR_ENH_DRAW_DISTANCE,room_values[3]}
            };
            atomic_store(&room_graphics_result,
                mdkr_video_config_runtime_room_graphics(room_changes,4));
        }
        pending_room_graphics=0;
    }
    const MdkrVideoConfig *config = mdkr_video_config_desired();
    size_t used = 0;
    for (int k = 0; k < MDKR_VIDEO_KEY_COUNT && used < sizeof(snapshot) - 1024; ++k) {
        const MdkrVideoSchema *s = mdkr_video_schema((MdkrVideoKey)k);
        const MdkrVideoValue *v = &config->values[k];
        char value[MDKR_VIDEO_STRING_MAX];
        if (s->type == MDKR_VIDEO_TYPE_STRING) snprintf(value, sizeof(value), "%s", v->text);
        else snprintf(value, sizeof(value), "%g", (double)v->number);
        /* The wire format is tab-delimited, never a parser for arbitrary files. */
        for (char *p = value; *p; ++p) if (*p == '\n' || *p == '\r' || *p == '\t') *p = ' ';
        int n = snprintf(snapshot + used, sizeof(snapshot) - used, "%s\t%d\t%d\t%g\t%g\t%s\n",
            s->name, s->type, s->scope, (double)s->min, (double)s->max, value);
        if (n < 0 || (size_t)n >= sizeof(snapshot) - used) break;
        used += (size_t)n;
    }
    pthread_mutex_unlock(&settings_lock);
}
JNIEXPORT jstring JNICALL Java_org_goldenballoon_mobile_GameActivity_nativeSettings(JNIEnv *env, jclass cls) {
    (void)cls;
    pthread_mutex_lock(&settings_lock);
    jstring result = (*env)->NewStringUTF(env, snapshot);
    pthread_mutex_unlock(&settings_lock);
    return result;
}
JNIEXPORT jboolean JNICALL Java_org_goldenballoon_mobile_GameActivity_nativeApply(JNIEnv *env, jclass cls,
    jobjectArray names, jobjectArray values) {
    (void)cls;
    if (!names || !values) return JNI_FALSE;
    int n = (*env)->GetArrayLength(env, names);
    if (n < 1 || n > MDKR_VIDEO_KEY_COUNT || n != (*env)->GetArrayLength(env, values)) return JNI_FALSE;
    pthread_mutex_lock(&settings_lock);
    if (pending_count) { pthread_mutex_unlock(&settings_lock); return JNI_FALSE; }
    int valid = 1;
    for (int i = 0; i < n && valid; ++i) {
        jstring jn = (*env)->GetObjectArrayElement(env, names, i);
        jstring jv = (*env)->GetObjectArrayElement(env, values, i);
        const char *name = jn ? (*env)->GetStringUTFChars(env, jn, NULL) : NULL;
        const char *value = jv ? (*env)->GetStringUTFChars(env, jv, NULL) : NULL;
        MdkrVideoKey key = name ? mdkr_video_key_from_name(name) : MDKR_VIDEO_KEY_COUNT;
        valid = key != MDKR_VIDEO_KEY_COUNT && value && strlen(value) < MDKR_VIDEO_STRING_MAX;
        if (valid) {
            strcpy(pending_values[i], value);
            pending[i] = (MdkrVideoRuntimeChange){key, pending_values[i]};
        }
        if (name) (*env)->ReleaseStringUTFChars(env, jn, name);
        if (value) (*env)->ReleaseStringUTFChars(env, jv, value);
        if (jn) (*env)->DeleteLocalRef(env, jn);
        if (jv) (*env)->DeleteLocalRef(env, jv);
    }
    if (valid) { atomic_store(&apply_result, -1); pending_count = n; }
    pthread_mutex_unlock(&settings_lock);
    return valid ? JNI_TRUE : JNI_FALSE;
}
JNIEXPORT jint JNICALL Java_org_goldenballoon_mobile_GameActivity_nativeApplyResult(JNIEnv *env, jclass cls) {
    (void)env; (void)cls; return atomic_load(&apply_result);
}
JNIEXPORT jboolean JNICALL Java_org_goldenballoon_mobile_GameActivity_nativeRoomGraphics(
    JNIEnv *env,jclass cls,jobjectArray values) {
    (void)cls;
    if(!values || (*env)->GetArrayLength(env,values)!=4)return JNI_FALSE;
    pthread_mutex_lock(&settings_lock);
    if(pending_room_graphics || pending_count){pthread_mutex_unlock(&settings_lock);return JNI_FALSE;}
    int valid=1;
    for(int i=0;i<4 && valid;i++){
        jstring item=(*env)->GetObjectArrayElement(env,values,i);
        const char *value=item?(*env)->GetStringUTFChars(env,item,NULL):NULL;
        valid=value && strlen(value)<MDKR_VIDEO_STRING_MAX;
        if(valid)strcpy(room_values[i],value);
        if(value)(*env)->ReleaseStringUTFChars(env,item,value);
        if(item)(*env)->DeleteLocalRef(env,item);
    }
    if(valid){atomic_store(&room_graphics_result,-1);pending_room_graphics=1;}
    pthread_mutex_unlock(&settings_lock);
    return valid?JNI_TRUE:JNI_FALSE;
}
JNIEXPORT jint JNICALL Java_org_goldenballoon_mobile_GameActivity_nativeRoomGraphicsResult(
    JNIEnv *env,jclass cls){(void)env;(void)cls;return atomic_load(&room_graphics_result);}
JNIEXPORT void JNICALL Java_org_goldenballoon_mobile_GameActivity_nativeRoomGraphicsReset(
    JNIEnv *env,jclass cls){
    (void)env;(void)cls;
    pthread_mutex_lock(&settings_lock);
    if(!pending_room_graphics){atomic_store(&room_graphics_result,-1);pending_room_graphics=2;}
    pthread_mutex_unlock(&settings_lock);
}
JNIEXPORT void JNICALL Java_org_goldenballoon_mobile_GameActivity_nativeOptions(JNIEnv *env, jclass cls,
    jboolean menu, jboolean hud, jboolean haptics, jboolean limiter) {
    (void)env; (void)cls;
    mdkr_android_set_options(menu, hud, haptics, limiter);
    if (menu) {
        // Covers both Android InputDevice and native USB/HID controller drivers.
        SDL_LockJoysticks();
        for (int i = 0; i < SDL_NumJoysticks(); ++i) {
            SDL_GameController *pad = SDL_GameControllerFromInstanceID(SDL_JoystickGetDeviceInstanceID(i));
            if (pad) SDL_GameControllerRumble(pad, 0, 0, 0);
        }
        SDL_UnlockJoysticks();
    }
}
JNIEXPORT jlong JNICALL Java_org_goldenballoon_mobile_GameActivity_nativeFrames(JNIEnv *env, jclass cls) {
    (void)env; (void)cls; return (jlong)mdkr_android_frame_count();
}
JNIEXPORT jint JNICALL Java_org_goldenballoon_mobile_GameActivity_nativeRumble(JNIEnv *env, jclass cls) {
    (void)env; (void)cls; return mdkr_android_rumble_value();
}
JNIEXPORT jstring JNICALL Java_org_goldenballoon_mobile_GameActivity_nativeOnlineNotice(
    JNIEnv *env, jclass cls) {
    (void)cls;
    char notice[128];
    if (!gb_v4_online_take_notice(notice, sizeof(notice))) return NULL;
    return (*env)->NewStringUTF(env, notice);
}

JNIEXPORT void JNICALL Java_org_goldenballoon_mobile_GameActivity_nativeOnlineConfig(
    JNIEnv *env, jclass cls, jboolean enabled, jstring playerName, jstring host, jstring region, jint port) {
    (void)cls;
    const char *name = playerName ? (*env)->GetStringUTFChars(env, playerName, NULL) : NULL;
    const char *server = host ? (*env)->GetStringUTFChars(env, host, NULL) : NULL;
    const char *area = region ? (*env)->GetStringUTFChars(env, region, NULL) : NULL;
    int safePort = (port > 0 && port <= 65535) ? port : 27312;
    gb_v41_region(area ? area : "??");
    gb_v4_online_configure(enabled != JNI_FALSE, name ? name : "Jugador",
                           server ? server : "AUTO", (uint16_t)safePort);
    if (name) (*env)->ReleaseStringUTFChars(env, playerName, name);
    if (server) (*env)->ReleaseStringUTFChars(env, host, server);
    if (area) (*env)->ReleaseStringUTFChars(env, region, area);
}

JNIEXPORT void JNICALL Java_org_goldenballoon_mobile_GameActivity_nativeOnlineExpectedPlayers(
    JNIEnv *env, jclass cls, jint count) {
    (void)env; (void)cls;
    gb_v4_online_set_expected_players((uint8_t)(count < 2 ? 2 : count > 4 ? 4 : count));
}

JNIEXPORT void JNICALL Java_org_goldenballoon_mobile_GameActivity_nativeOnlineRomFingerprint(
    JNIEnv *env, jclass cls, jstring fingerprint) {
    (void)cls;
    const char *value = fingerprint ? (*env)->GetStringUTFChars(env, fingerprint, NULL) : NULL;
    gb_v4_online_set_rom_fingerprint(value ? value : "");
    if (value) (*env)->ReleaseStringUTFChars(env, fingerprint, value);
}

JNIEXPORT jboolean JNICALL Java_org_goldenballoon_mobile_GameActivity_nativeOnlineRoomCode(
    JNIEnv *env, jclass cls, jstring code) {
    (void)cls;
    const char *raw = code ? (*env)->GetStringUTFChars(env, code, NULL) : NULL;
    int result = raw ? gb_v4_online_request_room_code(raw) : 0;
    if (raw) (*env)->ReleaseStringUTFChars(env, code, raw);
    return result ? JNI_TRUE : JNI_FALSE;
}
JNIEXPORT void JNICALL Java_org_goldenballoon_mobile_GameActivity_nativeRequestP2pLaunch(
    JNIEnv *env, jclass cls) {
    (void)env; (void)cls;
    atomic_store_explicit(&pending_p2p_launch_request, 1, memory_order_release);
}
JNIEXPORT void JNICALL Java_org_goldenballoon_mobile_GameActivity_nativeQuickMatchUpdate(
    JNIEnv *env, jclass cls, jint state, jint seconds_remaining, jint players, jint max_players, jstring message) {
    (void)cls;
    const char *text = message ? (*env)->GetStringUTFChars(env, message, NULL) : NULL;
    pthread_mutex_lock(&native_quick_match_lock);
    native_quick_match_state = state < 0 || state > 5 ? 5 : state;
    native_quick_match_seconds = seconds_remaining < 0 ? 0 : seconds_remaining > 60 ? 60 : seconds_remaining;
    native_quick_match_players = players < 0 ? 0 : players > 4 ? 4 : players;
    native_quick_match_max_players = max_players < 0 ? 0 : max_players > 4 ? 4 : max_players;
    snprintf(native_quick_match_message, sizeof(native_quick_match_message), "%s", text ? text : "");
    pthread_mutex_unlock(&native_quick_match_lock);
    if (text) (*env)->ReleaseStringUTFChars(env, message, text);
}
JNIEXPORT void JNICALL Java_org_goldenballoon_mobile_GameActivity_nativeQuickMatchSettings(
    JNIEnv *env, jclass cls, jint players, jint region_index) {
    (void)env; (void)cls;
    pthread_mutex_lock(&native_quick_match_lock);
    native_quick_match_setting_players = players < 2 ? 2 : players > 4 ? 4 : players;
    native_quick_match_setting_region = region_index < 0 ? 0 : region_index > 12 ? 12 : region_index;
    pthread_mutex_unlock(&native_quick_match_lock);
}
void mdkr_android_native_quick_match_get_settings(int *players, int *region_index) {
    pthread_mutex_lock(&native_quick_match_lock);
    if (players) *players = native_quick_match_setting_players;
    if (region_index) *region_index = native_quick_match_setting_region;
    pthread_mutex_unlock(&native_quick_match_lock);
}
void mdkr_android_native_quick_match_get_status(int *state, int *seconds_remaining, int *players, int *max_players, char *message, unsigned message_size) {
    pthread_mutex_lock(&native_quick_match_lock);
    if (state) *state = native_quick_match_state;
    if (seconds_remaining) *seconds_remaining = native_quick_match_seconds;
    if (players) *players = native_quick_match_players;
    if (max_players) *max_players = native_quick_match_max_players;
    if (message && message_size) snprintf(message, message_size, "%s", native_quick_match_message);
    pthread_mutex_unlock(&native_quick_match_lock);
}
static int mdkr_android_call_native_quick_match_method(const char *method_name, int players, int region_index, int with_settings) {
    JNIEnv *env = (JNIEnv *)SDL_AndroidGetJNIEnv();
    jobject activity = SDL_AndroidGetActivity();
    if (!env || !activity) return 0;
    jclass cls = (*env)->GetObjectClass(env, activity);
    if (!cls) { (*env)->DeleteLocalRef(env, activity); return 0; }
    jmethodID method = (*env)->GetMethodID(env, cls, method_name, with_settings ? "(II)V" : "()V");
    if (!method) {
        if ((*env)->ExceptionCheck(env)) (*env)->ExceptionClear(env);
        (*env)->DeleteLocalRef(env, cls); (*env)->DeleteLocalRef(env, activity); return 0;
    }
    if (with_settings) (*env)->CallVoidMethod(env, activity, method, (jint)players, (jint)region_index);
    else (*env)->CallVoidMethod(env, activity, method);
    int ok = !(*env)->ExceptionCheck(env);
    if (!ok) (*env)->ExceptionClear(env);
    (*env)->DeleteLocalRef(env, cls); (*env)->DeleteLocalRef(env, activity);
    return ok;
}
int mdkr_android_native_quick_match_start(int players, int region_index) {
    return mdkr_android_call_native_quick_match_method("startNativeQuickMatch", players, region_index, 1);
}
void mdkr_android_native_quick_match_cancel(void) {
    (void)mdkr_android_call_native_quick_match_method("cancelNativeQuickMatch", 0, 0, 0);
}
void mdkr_android_native_quick_match_save_settings(int players, int region_index) {
    (void)mdkr_android_call_native_quick_match_method("saveNativeQuickMatchSettings", players, region_index, 1);
}
int mdkr_android_native_take_p2p_launch_request(void) {
    return atomic_exchange_explicit(&pending_p2p_launch_request, 0, memory_order_acq_rel);
}

JNIEXPORT void JNICALL Java_org_goldenballoon_mobile_GameActivity_nativeQuickStart(
    JNIEnv *env, jclass cls, jboolean enabled) {
    (void)env; (void)cls;
    if (enabled) setenv("GB_QUICK_START", "1", 1);
    else unsetenv("GB_QUICK_START");
}
JNIEXPORT void JNICALL Java_org_goldenballoon_mobile_GameActivity_nativeLocalBosses(
    JNIEnv *env, jclass cls, jboolean enabled) {
    (void)env; (void)cls;
    atomic_store(&pending_local_bosses, enabled != JNI_FALSE ? 1 : 0);
}

JNIEXPORT jboolean JNICALL Java_org_goldenballoon_mobile_GameActivity_nativeOnlineRaceActive(
    JNIEnv *env, jclass cls) {
    (void)env; (void)cls;
    return mdkr_android_native_match_online_active() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL Java_org_goldenballoon_mobile_GameActivity_nativeMagicCheat(
    JNIEnv *env, jclass cls, jint cheat_id, jboolean enabled) {
    (void)env; (void)cls;
    if (cheat_id < 0 || cheat_id > 28) return;
    /* Only ordinary, retail gameplay modifiers can be reached from the mobile UI.
     * Debug/one-shot/progression flags are intentionally excluded. */
    switch (cheat_id) {
        case 0: case 1: case 2: case 4: case 5: case 6: case 7: case 8:
        case 11: case 12: case 13: case 14: case 15: case 16:
        case 17: case 18: case 19: case 20: case 21: case 22:
        case 23: case 24: case 25: break;
        default: return;
    }
    pthread_mutex_lock(&pending_magic_lock);
    pending_magic_state[cheat_id] = enabled != JNI_FALSE ? 1 : 2;
    pthread_mutex_unlock(&pending_magic_lock);
}

JNIEXPORT void JNICALL Java_org_goldenballoon_mobile_GameActivity_nativeRacerFormsEnabled(
    JNIEnv *env, jclass cls, jboolean enabled) {
    int value = enabled != JNI_FALSE;
    (void)env; (void)cls;
    /* The request flag is immediate so stale V4.6 form settings are ignored
     * when the selector option is off. The visual state itself changes only
     * in mdkr_android_settings_pump(), at an engine-owned safe boundary. */
    atomic_store_explicit(&requested_racer_forms_enabled, value, memory_order_release);
    if (!value) {
        atomic_store_explicit(&pending_wizpig_form, -1, memory_order_release);
        atomic_store_explicit(&pending_terry_form, -1, memory_order_release);
    }
    atomic_store_explicit(&pending_racer_forms_enabled, value, memory_order_release);
}

JNIEXPORT void JNICALL Java_org_goldenballoon_mobile_GameActivity_nativeSetRacerForm(
    JNIEnv *env, jclass cls, jint racer_identity, jint form) {
    (void)env; (void)cls;
    /* Forms are opt-in and local-only. */
    if (!atomic_load_explicit(&requested_racer_forms_enabled, memory_order_acquire)) return;
    /* Configuring P2P is not the same as an online race. Local forms remain
     * usable whenever the native match transport is inactive. */
    if (mdkr_android_native_match_online_active()) return;
    if (racer_identity == MOD_RACER_WIZPIG &&
        form >= WIZPIG_VISUAL_FORM_CLASSIC && form < WIZPIG_VISUAL_FORM_COUNT) {
        atomic_store_explicit(&pending_wizpig_form, form, memory_order_release);
    } else if (racer_identity == MOD_RACER_TERRY &&
               form >= TERRY_VISUAL_FORM_AUTO && form < TERRY_VISUAL_FORM_COUNT) {
        atomic_store_explicit(&pending_terry_form, form, memory_order_release);
    }
}

JNIEXPORT void JNICALL Java_org_goldenballoon_mobile_GameActivity_nativeRemote(JNIEnv *env, jclass cls,
    jint port, jint buttons, jint x, jint y, jboolean active) {
    (void)env; (void)cls;
    mdkr_android_remote_update(port, buttons, x, y, active, SDL_GetTicks64());
}
void mdkr_android_online_remote_update(int port, int buttons, int x, int y, int active) {
    mdkr_android_remote_update(port, buttons, x, y, active, SDL_GetTicks64());
}

int mdkr_android_request_local_room(int action) {
    JNIEnv *env = (JNIEnv *)SDL_AndroidGetJNIEnv();
    jobject activity = SDL_AndroidGetActivity();
    if (!env || !activity) return 0;
    jclass cls = (*env)->GetObjectClass(env, activity);
    if (!cls) { (*env)->DeleteLocalRef(env, activity); return 0; }
    jmethodID method = (*env)->GetMethodID(env, cls, "openNativeMultiplayerLink", "(I)V");
    if (!method) {
        if ((*env)->ExceptionCheck(env)) (*env)->ExceptionClear(env);
        (*env)->DeleteLocalRef(env, cls);
        (*env)->DeleteLocalRef(env, activity);
        return 0;
    }
    (*env)->CallVoidMethod(env, activity, method, (jint)action);
    if ((*env)->ExceptionCheck(env)) {
        (*env)->ExceptionClear(env);
        (*env)->DeleteLocalRef(env, cls);
        (*env)->DeleteLocalRef(env, activity);
        return 0;
    }
    (*env)->DeleteLocalRef(env, cls);
    (*env)->DeleteLocalRef(env, activity);
    return 1;
}

int mdkr_android_read_remote(int port, uint16_t *buttons, int8_t *x, int8_t *y) {
    return mdkr_android_remote_read(port, buttons, x, y, SDL_GetTicks64());
}
/* Android also supports 32-bit ARM devices. The engine keeps ROM-facing
 * pointers in its explicit native-pointer/token layer; this bridge only uses
 * fixed-width JNI/input values and therefore must not impose an LP64-only
 * build gate. */
static _Atomic uint32_t touch_state;
void mdkr_android_read_touch(uint16_t *buttons, int8_t *x, int8_t *y) {
    uint32_t value = atomic_load_explicit(&touch_state, memory_order_relaxed);
    *buttons = (uint16_t)value;
    *x = (int8_t)(value >> 16); *y = (int8_t)(value >> 24);
}
JNIEXPORT void JNICALL Java_org_goldenballoon_mobile_GameActivity_nativeTouch(
    JNIEnv *env, jclass cls, jint buttons, jint x, jint y) {
    (void)env; (void)cls;
    if (x < -80) x = -80; if (x > 80) x = 80;
    if (y < -80) y = -80; if (y > 80) y = 80;
    uint32_t value = (uint16_t)buttons | ((uint32_t)(uint8_t)x << 16)
                   | ((uint32_t)(uint8_t)y << 24);
    atomic_store_explicit(&touch_state, value, memory_order_relaxed);
}
JNIEXPORT jstring JNICALL Java_org_goldenballoon_mobile_LauncherActivity_nativeRomBuild(
    JNIEnv *env, jclass cls, jstring path) {
    (void)cls;
    const char *name = (*env)->GetStringUTFChars(env, path, NULL);
    if (!name) return NULL;
    FILE *f = fopen(name, "rb");
    (*env)->ReleaseStringUTFChars(env, path, name);
    if (!f) return (*env)->NewStringUTF(env, "");
    uint8_t *bytes = malloc(DKR_ROM_SIZE_BYTES);
    if (!bytes) { fclose(f); return (*env)->NewStringUTF(env, ""); }
    size_t n = fread(bytes, 1, DKR_ROM_SIZE_BYTES, f);
    int extra = fgetc(f), io_error = ferror(f);
    fclose(f);
    DkrRomValidation result;
    int valid = 0;
    if (!io_error && n == DKR_ROM_SIZE_BYTES && extra == EOF)
        valid = dkr_rom_validate_image(bytes, (uint32_t)n, "ROM", NULL, &result);
    const char *build = valid && result.id.decompBuild != NULL ? result.id.decompBuild : "";
    jstring answer = (*env)->NewStringUTF(env, build);
    free(bytes);
    return answer;
}

JNIEXPORT jstring JNICALL Java_org_goldenballoon_mobile_LauncherActivity_nativeValidate(
    JNIEnv *env, jclass cls, jstring path) {
    (void)cls;
    const char *name = (*env)->GetStringUTFChars(env, path, NULL);
    if (!name) return NULL;
    FILE *f = fopen(name, "rb");
    (*env)->ReleaseStringUTFChars(env, path, name);
    if (!f) return (*env)->NewStringUTF(env, "No se puede abrir la ROM.");
    uint8_t *bytes = malloc(DKR_ROM_SIZE_BYTES);
    if (!bytes) { fclose(f); return (*env)->NewStringUTF(env, "Memoria insuficiente."); }
    size_t n = fread(bytes, 1, DKR_ROM_SIZE_BYTES, f);
    int extra = fgetc(f), io_error = ferror(f);
    fclose(f);
    DkrRomValidation result;
    int valid = 0;
    if (!io_error && n == DKR_ROM_SIZE_BYTES && extra == EOF)
        valid = dkr_rom_validate_image(bytes, (uint32_t)n, "ROM", NULL, &result);
    free(bytes);
    if (io_error || n != DKR_ROM_SIZE_BYTES || extra != EOF)
        return (*env)->NewStringUTF(env, "La ROM debe tener exactamente 12 MiB, sin comprimir.");
    return valid ? NULL : (*env)->NewStringUTF(env, result.message);
}
int mdkr64_headless_main(int argc, char **argv);
JNIEXPORT int SDL_main(int argc, char **argv);
JNIEXPORT int SDL_main(int argc, char **argv) {
    const char *root = SDL_AndroidGetInternalStoragePath();
    if (!root || chdir(root)) {
        SDL_ShowSimpleMessageBox(SDL_MESSAGEBOX_ERROR, "Golden Balloon", "No se puede abrir el almacenamiento interno.", NULL);
        return 1;
    }
    if (mkdir("saves", 0700) && access("saves", W_OK)) return 1;
    /* One fresh native log per game launch. Never mix the prior session into
       the current report: the launcher offers/exported the previous crash
       before this process is created. Remove the old compatibility artifact. */
    (void)remove("session-previous.log");
    if (!freopen("session.log", "w", stdout) || !freopen("session.log", "w", stderr)) return 1;
    setvbuf(stdout, NULL, _IOLBF, 0); setvbuf(stderr, NULL, _IOLBF, 0);
    gb_android_log("V4.4: native entry ABI=%s pointer_bits=%u SDL=%d.%d.%d NEON=%d",
#if defined(__aarch64__)
        "arm64-v8a",
#else
        "armeabi-v7a",
#endif
        (unsigned)(sizeof(void *) * 8), SDL_MAJOR_VERSION, SDL_MINOR_VERSION,
        SDL_PATCHLEVEL, (int)SDL_HasNEON());
    setenv("MDKR_SAVE_DIR", "saves", 1);
    setenv("MDKR_VIDEO_CONFIG_PATH", "video.ini", 1);
    /* This Android build only compiles the GLES renderer; normalize any
       stale environment value left by an older launcher. */
    setenv("MDKR_RENDERER", "gl", 1);
    unsetenv("GB_VULKAN");
    SDL_SetHint(SDL_HINT_ORIENTATIONS, "LandscapeLeft LandscapeRight");
    SDL_SetHint(SDL_HINT_ANDROID_BLOCK_ON_PAUSE, "1");
    SDL_SetHint(SDL_HINT_ANDROID_BLOCK_ON_PAUSE_PAUSEAUDIO, "1");
    int status = mdkr64_headless_main(argc, argv);
    fprintf(stderr, "[ANDROID] Engine exit=%d\n", status);
    if (status) SDL_ShowSimpleMessageBox(SDL_MESSAGEBOX_ERROR, "Golden Balloon",
        "El motor no pudo iniciar. Vuelve al inicio y comparte el registro de diagnostico.", NULL);
    return status;
}
