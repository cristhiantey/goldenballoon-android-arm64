/* One engine per phone. The Java carrier moves only numbered pad samples. */
#include <jni.h>
#include <pthread.h>
#include <stdint.h>
#include <string.h>
#include <stdio.h>
#include <stdlib.h>
#include <time.h>
#include <stdatomic.h>
#include "rom_validation.h"
#include "net/net_roster_runtime.h"
#include "net/match_input_runtime.h"
#include "net/match_transport.h"
#include "net/party_link.h"
#include "game.h"
#include "online/online_trackselect.h"
#include "online/online_vehicleselect.h"
#include "joypad.h"
#include "PR/os_cont.h"
extern OSContPad gControllerCurrData[4], gControllerPrevData[4];
extern u16 gControllerButtonsPressed[4], gControllerButtonsReleased[4], gButtonMask;

#define QUEUE_SIZE 512u
/* A bounded input pipeline absorbs wireless scheduling jitter. Both endpoints
 * consume the exact numbered samples they sent, so menu/race state remains
 * deterministic. Four ticks add at most four simulation ticks of input delay. */
#define INPUT_LOOKAHEAD 4u
#define ONLINE_LOOKAHEAD_MIN 0u
#define ONLINE_LOOKAHEAD_MAX 1u
typedef struct {
    uint32_t tick;
    MdkrPadSample sample;
} Outbound;
static pthread_mutex_t lock = PTHREAD_MUTEX_INITIALIZER;
static pthread_cond_t changed = PTHREAD_COND_INITIALIZER;
static MdkrSessionBridge bridge;
static MdkrMatchTransport transport;
static Outbound outbound[QUEUE_SIZE];
static unsigned head, tail;
static MdkrPadSample authored_local[QUEUE_SIZE];
static uint32_t authored_through;
static uint32_t epoch;
static unsigned remote_slot; /* legacy 2P local-room peer slot */
static _Atomic int active;
static int disconnected;
static uint32_t remote_through[MDKR_MATCH_SLOTS];
static _Atomic int online_transport_mode;
static _Atomic unsigned online_lookahead_ticks = 0u;
static _Atomic unsigned online_bot_count;
static _Atomic int menu_connected;
static _Atomic int selection_started;
static _Atomic int title_reset_pending;
static _Atomic int peer_menu_entry_pending;
static int state_pending;
static int state_values[10];
static MdkrPartyLinkLocalIntent staged_intent;
static int intent_pending;
static int staged_vehicle_confirmed;
static int local_slot, entry_requested, entry_allowed, menu_sync, menu_race_pending, menu_launch_pending;
static MdkrPadSample local_pad, menu_previous[2], menu_remote[QUEUE_SIZE];
static MdkrPadSample authored_menu[QUEUE_SIZE];
static uint32_t menu_tick, menu_remote_tick, menu_authored_through;
static Outbound menu_outbound[QUEUE_SIZE];
static unsigned menu_head, menu_tail;
static int menu_race[5];
static _Atomic int match_started;
static _Atomic int retire_pending;
static _Atomic int launch_failed;
int mdkr_android_native_match_take_launch_failure(void) { return atomic_exchange(&launch_failed,0); }
static MdkrSessionLaunchV3 pending_launch;
static int preparing, preparation_complete, preparation_ok;
static int pending_is_online;
static bool drain(void *ctx,uint32_t e,uint32_t tick,
    const MdkrPadSample physical[MDKR_SESSION_MAX_PLAYERS],unsigned count,MdkrInputSet *out);
static bool read_tick(void *ctx,uint32_t e,uint32_t tick,MdkrInputSet *out);
static bool take_dirty(void *ctx,uint32_t e,uint32_t *tick);
static bool ai_mask(void *ctx,uint32_t e,uint32_t tick,uint8_t *mask);

int mdkr_android_native_match_connected(void) { return atomic_load(&menu_connected); }
int mdkr_android_native_match_local_slot(void) {
    pthread_mutex_lock(&lock);
    int slot = local_slot;
    pthread_mutex_unlock(&lock);
    return slot;
}
int mdkr_android_native_match_take_title_reset(void) {
    int requested=atomic_exchange(&title_reset_pending,0);
    return requested && !entry_requested && !atomic_load(&selection_started);
}
JNIEXPORT void JNICALL Java_org_goldenballoon_mobile_NativeRoom_requestTitleReset(
    JNIEnv *env,jclass cls) {
    (void)env;(void)cls;
    if(atomic_load(&menu_connected))atomic_store(&title_reset_pending,1);
}
int mdkr_android_native_match_selection_started(void) { return atomic_load(&selection_started); }
int mdkr_android_native_match_guest_at_title(void) {
    pthread_mutex_lock(&lock);
    int guest=atomic_load(&menu_connected) && local_slot==1 && !entry_requested;
    pthread_mutex_unlock(&lock);
    return guest;
}
int mdkr_android_native_match_take_peer_entry(void) {
    return atomic_exchange(&peer_menu_entry_pending,0);
}
JNIEXPORT void JNICALL Java_org_goldenballoon_mobile_NativeRoom_requestPeerMenuEntry(
    JNIEnv *env,jclass cls) {
    (void)env;(void)cls;
    if(atomic_load(&menu_connected))atomic_store(&peer_menu_entry_pending,1);
}
int mdkr_android_native_match_begin_selection(void) {
    pthread_mutex_lock(&lock);
    if(!atomic_load(&menu_connected)){pthread_mutex_unlock(&lock);return 0;}
    entry_requested=1;pthread_cond_broadcast(&changed);
    struct timespec deadline;clock_gettime(CLOCK_REALTIME,&deadline);deadline.tv_sec+=12;
    while(!entry_allowed && !disconnected)
        if(pthread_cond_timedwait(&changed,&lock,&deadline)!=0)break;
    int ok=entry_allowed && !disconnected;
    if(ok)atomic_store(&selection_started,1);
    pthread_mutex_unlock(&lock);
    return ok;
}
JNIEXPORT jboolean JNICALL Java_org_goldenballoon_mobile_NativeRoom_pollMenuEntry(JNIEnv *env,jclass cls){
    (void)env;(void)cls;pthread_mutex_lock(&lock);int value=entry_requested;pthread_mutex_unlock(&lock);
    return value?JNI_TRUE:JNI_FALSE;
}
JNIEXPORT void JNICALL Java_org_goldenballoon_mobile_NativeRoom_allowMenuEntry(JNIEnv *env,jclass cls,jint slot){
    (void)env;(void)cls;pthread_mutex_lock(&lock);
    if(slot==0 || slot==1){local_slot=slot;entry_allowed=1;menu_sync=1;
        menu_tick=menu_remote_tick=menu_authored_through=0;
        menu_head=menu_tail=0;
        memset(menu_previous,0,sizeof(menu_previous));pthread_cond_broadcast(&changed);}
    pthread_mutex_unlock(&lock);
}
void mdkr_android_native_match_capture_local_pad(u16 buttons,s8 x,s8 y){
    if(x>80)x=80;else if(x< -80)x=-80;
    if(y>80)y=80;else if(y< -80)y=-80;
    pthread_mutex_lock(&lock);local_pad=(MdkrPadSample){buttons,x,y,1};pthread_mutex_unlock(&lock);
}
int mdkr_android_native_match_menu_frame(void){
    pthread_mutex_lock(&lock);
    if(!menu_sync || menu_race_pending || disconnected){int ok=!disconnected;pthread_mutex_unlock(&lock);return ok;}
    uint32_t tick=++menu_tick;
    while(menu_authored_through<tick+INPUT_LOOKAHEAD){
        if(menu_head-menu_tail>=QUEUE_SIZE){disconnected=1;pthread_mutex_unlock(&lock);return 0;}
        uint32_t future=++menu_authored_through;
        authored_menu[future%QUEUE_SIZE]=local_pad;
        menu_outbound[menu_head++%QUEUE_SIZE]=(Outbound){future,local_pad};
    }
    pthread_cond_broadcast(&changed);
    struct timespec deadline;clock_gettime(CLOCK_REALTIME,&deadline);deadline.tv_sec+=12;
    while(menu_remote_tick<tick && !disconnected)
        if(pthread_cond_timedwait(&changed,&lock,&deadline)!=0)break;
    if(disconnected || menu_remote_tick<tick){disconnected=1;pthread_mutex_unlock(&lock);return 0;}
    MdkrPadSample samples[2];samples[local_slot]=authored_menu[tick%QUEUE_SIZE];
    samples[1-local_slot]=menu_remote[tick%QUEUE_SIZE];
    for(int i=0;i<2;i++){
        gControllerPrevData[i].button=menu_previous[i].buttons;
        gControllerPrevData[i].stick_x=menu_previous[i].stick_x;
        gControllerPrevData[i].stick_y=menu_previous[i].stick_y;
        gControllerCurrData[i].button=samples[i].buttons;
        gControllerCurrData[i].stick_x=samples[i].stick_x;
        gControllerCurrData[i].stick_y=samples[i].stick_y;
        gControllerCurrData[i].errno=0;
        gControllerButtonsPressed[i]=(samples[i].buttons & ~menu_previous[i].buttons)&gButtonMask;
        gControllerButtonsReleased[i]=(menu_previous[i].buttons & ~samples[i].buttons)&gButtonMask;
        menu_previous[i]=samples[i];
    }
    pthread_mutex_unlock(&lock);return 1;
}
JNIEXPORT jintArray JNICALL Java_org_goldenballoon_mobile_NativeRoom_nextMenuInput(JNIEnv *env,jclass cls){
    (void)cls;int v[4];pthread_mutex_lock(&lock);
    if(!menu_sync || menu_head==menu_tail){pthread_mutex_unlock(&lock);return NULL;}
    Outbound f=menu_outbound[menu_tail++%QUEUE_SIZE];
    v[0]=f.tick;v[1]=f.sample.buttons;v[2]=f.sample.stick_x;v[3]=f.sample.stick_y;
    pthread_mutex_unlock(&lock);jintArray a=(*env)->NewIntArray(env,4);
    if(a)(*env)->SetIntArrayRegion(env,a,0,4,v);return a;
}
JNIEXPORT jboolean JNICALL Java_org_goldenballoon_mobile_NativeRoom_acceptMenuInput(
    JNIEnv *env,jclass cls,jint tick,jint buttons,jint x,jint y){
    (void)env;(void)cls;
    if(tick<=0 || buttons<0 || buttons>65535 || x< -80 || x>80 || y< -80 || y>80)return JNI_FALSE;
    pthread_mutex_lock(&lock);int ok=menu_sync && (uint32_t)tick==menu_remote_tick+1 && !disconnected;
    if(ok){menu_remote[(uint32_t)tick%QUEUE_SIZE]=(MdkrPadSample){buttons,x,y,1};
        menu_remote_tick=(uint32_t)tick;pthread_cond_broadcast(&changed);}
    pthread_mutex_unlock(&lock);return ok?JNI_TRUE:JNI_FALSE;
}
void mdkr_android_native_match_retail_race(const int values[5]){
    pthread_mutex_lock(&lock);if(menu_sync && !menu_race_pending){memcpy(menu_race,values,sizeof(menu_race));
        menu_race_pending=1;}pthread_mutex_unlock(&lock);
}
int mdkr_android_native_match_race_pending(void){
    pthread_mutex_lock(&lock);int pending=menu_race_pending && !disconnected;
    pthread_mutex_unlock(&lock);return pending;
}
JNIEXPORT jintArray JNICALL Java_org_goldenballoon_mobile_NativeRoom_pollRetailRace(JNIEnv *env,jclass cls){
    (void)cls;int v[5];pthread_mutex_lock(&lock);int ready=menu_race_pending;
    if(ready)memcpy(v,menu_race,sizeof(v));pthread_mutex_unlock(&lock);
    if(!ready)return NULL;jintArray a=(*env)->NewIntArray(env,5);
    if(a)(*env)->SetIntArrayRegion(env,a,0,5,v);return a;
}
JNIEXPORT void JNICALL Java_org_goldenballoon_mobile_NativeRoom_beginNativeRace(JNIEnv *env,jclass cls){
    (void)env;(void)cls;pthread_mutex_lock(&lock);
    if(menu_race_pending && active)menu_launch_pending=1;pthread_mutex_unlock(&lock);
}
int mdkr_android_native_match_take_race_launch(void){
    pthread_mutex_lock(&lock);int value=menu_launch_pending;menu_launch_pending=0;
    if(value)menu_sync=0;pthread_mutex_unlock(&lock);return value;
}
/* Only the engine frame thread publishes its roster and input source. The
 * Bluetooth/Wi-Fi reader submits a value copy and waits for this boundary. */
void mdkr_android_native_match_apply_pending(void) {
    pthread_mutex_lock(&lock);
    if (mdkr_party_link_active()) {
        MdkrPartyLinkLocalIntent intent;
        if(mdkr_party_link_intent_poll(&intent)) {
            staged_intent=intent;intent_pending=1;
            staged_vehicle_confirmed=mdkr_online_vehicleselect_stage_confirmed_round()!=0;
        }
    }
    if (state_pending && mdkr_party_link_active()) {
        MdkrPartyLinkSnapshot snapshot={0};
        snapshot.phase=(uint8_t)state_values[0];
        snapshot.mode=(uint8_t)state_values[8];
        snapshot.configured_track=(uint16_t)state_values[7];
        snapshot.cup_id=0xFF;
        for(int i=0;i<2;i++) {
            snapshot.seats[i].occupied=1;
            snapshot.seats[i].connected=1;
            snapshot.seats[i].is_host=(i==0);
            snapshot.seats[i].is_local=(i==state_values[9]);
            snapshot.seats[i].character_id=(uint8_t)state_values[1+i*3];
            snapshot.seats[i].vehicle_id=(uint8_t)state_values[2+i*3];
            snapshot.seats[i].ready=(uint8_t)state_values[3+i*3];
            snprintf(snapshot.seats[i].name,sizeof(snapshot.seats[i].name),"J%d",i+1);
        }
        mdkr_party_link_publish(&snapshot);
        state_pending=0;
    }
    if (atomic_exchange(&retire_pending,0) && !atomic_load(&match_started)) {
        active=0;preparing=0;preparation_complete=1;preparation_ok=0;
        mdkr_match_input_runtime_clear();
        mdkr_net_roster_runtime_clear();
        pthread_cond_broadcast(&changed);
    }
    if (!preparing || preparation_complete) {
        pthread_mutex_unlock(&lock); return;
    }
    MdkrSessionLaunchV3 launch=pending_launch;
    launch.match.manifest.vehicle_mask=mdkr_online_trackselect_narrow_2p(
        (uint8_t)(leveltable_vehicle_usable(launch.match.manifest.track_id)&7),
        launch.match.manifest.track_id, launch.match.manifest.slot_count);
    active=0; disconnected=0; head=tail=0; authored_through=0;
    memset(remote_through,0,sizeof(remote_through));
    atomic_store(&match_started,0);
    mdkr_match_input_runtime_clear();
    mdkr_net_roster_runtime_clear();
    mdkr_session_bridge_init(&bridge);
    bool ok=mdkr_session_bridge_apply_launch_v3(&bridge,&launch) &&
            mdkr_session_bridge_set_engine_phase(&bridge,MDKR_ENGINE_BOOTING) &&
            mdkr_session_bridge_set_engine_phase(&bridge,MDKR_ENGINE_READY) &&
            mdkr_session_bridge_set_engine_phase(&bridge,MDKR_ENGINE_RACING) &&
            mdkr_match_transport_init(&transport,&bridge,1) &&
            mdkr_net_roster_runtime_install_launch(&launch.match,&bridge.roster);
    if(ok) {
        const MdkrMatchInputSource source={MDKR_MATCH_INPUT_SOURCE_VERSION,
            launch.match.manifest.match_epoch,&bridge,drain,read_tick,take_dirty,ai_mask};
        ok=mdkr_match_input_runtime_install(&source);
    }
    if(!ok) {
        mdkr_match_input_runtime_clear();
        mdkr_net_roster_runtime_clear();
        if (pending_is_online) {
            preparing=0;
            atomic_store(&launch_failed,1);
            atomic_store(&selection_started,0);
            fprintf(stderr,"[online-boot] native launch rejected; restoring lobby\n");
        }
    }
    epoch=launch.match.manifest.match_epoch;
    remote_slot=launch.local_slot_mask==1u?1u:0u;
    active=ok;preparation_ok=ok;preparation_complete=1;
    atomic_store(&match_started,ok ? 1 : 0);
    if (pending_is_online) {
        atomic_store(&online_transport_mode, ok ? 1 : 0);
        if (ok) menu_launch_pending=1;
        pending_is_online=0;
    } else {
        atomic_store(&online_transport_mode,0);
    }
    pthread_cond_broadcast(&changed);
    pthread_mutex_unlock(&lock);
}
JNIEXPORT void JNICALL Java_org_goldenballoon_mobile_NativeRoom_setMenuConnected(
    JNIEnv *env,jclass cls,jboolean connected) {
    (void)env;(void)cls;
    atomic_store(&menu_connected, connected != JNI_FALSE);
    pthread_mutex_lock(&lock);
    if (connected != JNI_FALSE) {
        /* A second room must never inherit the prior room's menu barrier,
         * result, queue counters or slot assignment. */
        disconnected=0;local_slot=-1;entry_requested=0;entry_allowed=0;
        menu_sync=0;menu_race_pending=0;menu_launch_pending=0;
        menu_tick=menu_remote_tick=menu_authored_through=0;
        menu_head=menu_tail=0;
        memset(menu_previous,0,sizeof(menu_previous));
        atomic_store(&selection_started,0);
        atomic_store(&peer_menu_entry_pending,0);
        atomic_store(&title_reset_pending,0);
    }
    if (connected == JNI_FALSE) {
        atomic_store(&selection_started, 0);
        atomic_store(&peer_menu_entry_pending,0);
        disconnected=1;menu_sync=0;menu_race_pending=0;
        menu_launch_pending=0;entry_allowed=0;entry_requested=0;
        pthread_cond_broadcast(&changed);
    }
    pthread_mutex_unlock(&lock);
}
JNIEXPORT void JNICALL Java_org_goldenballoon_mobile_NativeRoom_setMenuSlot(
    JNIEnv *env,jclass cls,jint slot) {
    (void)env;(void)cls;
    pthread_mutex_lock(&lock);
    if(atomic_load(&menu_connected) && (slot==0 || slot==1))local_slot=slot;
    pthread_mutex_unlock(&lock);
}
JNIEXPORT jintArray JNICALL Java_org_goldenballoon_mobile_NativeRoom_pollSelectionIntent(
    JNIEnv *env,jclass cls) {
    (void)cls;
    pthread_mutex_lock(&lock);
    if(!intent_pending){pthread_mutex_unlock(&lock);return NULL;}
    MdkrPartyLinkLocalIntent intent=staged_intent;
    int stage=staged_vehicle_confirmed;
    intent_pending=0;
    pthread_mutex_unlock(&lock);
    jint values[9]={intent.hover_character,intent.vehicle_id,intent.confirmed,
        intent.ready,intent.backout,intent.start_requested,intent.mode,intent.config_track,stage};
    jintArray array=(*env)->NewIntArray(env,9);
    if(array)(*env)->SetIntArrayRegion(env,array,0,9,values);
    return array;
}
JNIEXPORT void JNICALL Java_org_goldenballoon_mobile_NativeRoom_pushSelectionState(
    JNIEnv *env,jclass cls,jintArray array) {
    (void)cls;
    if(!array || (*env)->GetArrayLength(env,array)!=10)return;
    jint values[10];(*env)->GetIntArrayRegion(env,array,0,10,values);
    pthread_mutex_lock(&lock);
    for(int i=0;i<10;i++)state_values[i]=values[i];
    state_pending=1;
    pthread_mutex_unlock(&lock);
}

static bool sample_for_tick(void *unused, uint32_t requested_epoch, uint32_t tick,
                           MdkrInputSet *out) {
    (void)unused;
    pthread_mutex_lock(&lock);
    int ok = active && !disconnected && requested_epoch == epoch &&
             mdkr_match_transport_inputs_for_tick(&transport, epoch, tick, out);
    pthread_mutex_unlock(&lock);
    return ok;
}
static bool drain(void *unused, uint32_t requested_epoch, uint32_t tick,
                  const MdkrPadSample physical[MDKR_SESSION_MAX_PLAYERS],
                  unsigned count, MdkrInputSet *out) {
    (void)unused;
    if (count == 0 || !out) return false;
    pthread_mutex_lock(&lock);
    if (!active || disconnected || requested_epoch != epoch ||
        tick==0 || tick>authored_through+1 ||
        head - tail + (atomic_load(&online_transport_mode) ? atomic_load(&online_lookahead_ticks) : INPUT_LOOKAHEAD) + 1u >= QUEUE_SIZE) {
        pthread_mutex_unlock(&lock); return false;
    }
    /* Ship a few future physical-pad snapshots while the renderer is free.
     * The local transport later consumes the same cached snapshot for tick,
     * avoiding one network round trip for every rendered frame. */
    {
    const unsigned lookahead = atomic_load(&online_transport_mode) ? atomic_load(&online_lookahead_ticks) : INPUT_LOOKAHEAD;
    while (authored_through < tick + lookahead) {
        uint32_t future=++authored_through;
        authored_local[future%QUEUE_SIZE]=physical[0];
        outbound[head++%QUEUE_SIZE]=(Outbound){future,physical[0]};
    }
    }
    pthread_cond_broadcast(&changed);
    int remotes_ready = 0;
    for (unsigned slot=0; slot<MDKR_MATCH_SLOTS; slot++) {
        const uint8_t bit=(uint8_t)(1u<<slot);
        if ((transport.remote_slot_mask & bit) != 0u && remote_through[slot] < tick) {
            remotes_ready=0;
            break;
        }
        remotes_ready=1;
    }

    /* WAN must never pace the renderer.  The transport already owns a bounded
     * repeat-last predictor plus rollback correction, so blocking here on an
     * Internet packet turns network latency directly into low FPS.  Local
     * Wi-Fi/Bluetooth keeps its original lockstep wait; Online drains
     * immediately and repairs late-but-valid inputs through the dirty-tick
     * rollback path. */
    if (!atomic_load(&online_transport_mode) && !remotes_ready) {
        struct timespec deadline;
        clock_gettime(CLOCK_REALTIME, &deadline);
        deadline.tv_sec += 12;
        while (active && !disconnected && !remotes_ready) {
            if (pthread_cond_timedwait(&changed, &lock, &deadline) != 0) break;
            remotes_ready = 1;
            for (unsigned slot=0; slot<MDKR_MATCH_SLOTS; slot++) {
                const uint8_t bit=(uint8_t)(1u<<slot);
                if ((transport.remote_slot_mask & bit) != 0u && remote_through[slot] < tick) {
                    remotes_ready=0;
                    break;
                }
            }
        }
    }
    bool ok = active && !disconnected &&
              (atomic_load(&online_transport_mode) || remotes_ready) &&
              mdkr_match_transport_drain_tick(&transport, epoch, tick,
                                               &authored_local[tick%QUEUE_SIZE], 1u);
    if (ok) {
        const MdkrInputSet *latest = mdkr_session_bridge_inputs(&bridge, NULL);
        ok = latest != NULL;
        if (ok) *out = *latest;
    }
    if (!ok) disconnected = 1;
    pthread_mutex_unlock(&lock);
    return ok;
}
static bool read_tick(void *ctx, uint32_t e, uint32_t tick, MdkrInputSet *out) {
    return sample_for_tick(ctx,e,tick,out);
}
static bool take_dirty(void *ctx, uint32_t e, uint32_t *tick) {
    (void)ctx;
    pthread_mutex_lock(&lock);
    bool ok = active && e == epoch &&
              mdkr_match_transport_take_dirty(&transport, tick);
    pthread_mutex_unlock(&lock);
    return ok;
}
static bool ai_mask(void *ctx, uint32_t e, uint32_t tick, uint8_t *mask) {
    (void)ctx;
    pthread_mutex_lock(&lock);
    bool ok = active && e == epoch &&
              mdkr_match_transport_ai_takeover_mask_for_tick(&transport,e,tick,mask);
    pthread_mutex_unlock(&lock);
    return ok;
}
static int hex_byte(char a, char b) {
    int hi = a >= '0' && a <= '9' ? a-'0' : a >= 'a' && a <= 'f' ? a-'a'+10 : -1;
    int lo = b >= '0' && b <= '9' ? b-'0' : b >= 'a' && b <= 'f' ? b-'a'+10 : -1;
    return hi < 0 || lo < 0 ? -1 : (hi<<4)|lo;
}
static int inspect_rom(const char *path, DkrRomValidation *result) {
    FILE *file = fopen(path, "rb");
    long length;
    uint8_t *rom;
    size_t size;
    int error;
    DkrRomValidationOptions managed_mod = {0, 1};
    int ok;
    if (!file) return 0;
    if (fseek(file, 0, SEEK_END) != 0 || (length = ftell(file)) < 0 ||
        (uint64_t)length > DKR_ROM_MAX_SIZE_BYTES ||
        fseek(file, 0, SEEK_SET) != 0) {
        fclose(file);
        return 0;
    }
    if (length < 0x40 || (length & 3L) != 0) {
        fclose(file);
        return 0;
    }
    rom = (uint8_t *)malloc((size_t)length);
    if (!rom) { fclose(file); return 0; }
    size = fread(rom, 1, (size_t)length, file);
    error = ferror(file);
    fclose(file);
    ok = !error && size == (size_t)length &&
         dkr_rom_validate_image(rom, (uint32_t)size, path,
                                &managed_mod, result);
    free(rom);
    return ok;
}
JNIEXPORT jstring JNICALL Java_org_goldenballoon_mobile_NativeRoom_fingerprint(
    JNIEnv *env, jclass cls, jstring path) {
    (void)cls;
    const char *name=(*env)->GetStringUTFChars(env,path,NULL);
    DkrRomValidation result={0};
    int ok=name && inspect_rom(name,&result);
    if(name)(*env)->ReleaseStringUTFChars(env,path,name);
    if(!ok) return NULL;
    char value[80];
    snprintf(value,sizeof(value),"%s:%s",result.id.decompBuild,result.sha256);
    return (*env)->NewStringUTF(env,value);
}
JNIEXPORT jboolean JNICALL Java_org_goldenballoon_mobile_NativeRoom_prepare(
    JNIEnv *env,jclass cls,jstring fingerprint,jint localSlot,jint matchEpoch,
    jlong seed,jint firstCharacter,jint secondCharacter,jint firstVehicle,
    jint secondVehicle,jint track) {
    (void)cls;
    const char *fp=(*env)->GetStringUTFChars(env,fingerprint,NULL);
    MdkrSessionLaunchV3 launch={0};
    if(!fp || (localSlot!=0 && localSlot!=1) || matchEpoch<=0 ||
       firstCharacter<0 || firstCharacter>=10 || secondCharacter<0 ||
       secondCharacter>=10 || firstCharacter==secondCharacter ||
       firstVehicle<0 || firstVehicle>2 || secondVehicle<0 || secondVehicle>2 ||
       track<0 || track>33) {
        if(fp)(*env)->ReleaseStringUTFChars(env,fingerprint,fp);
        return JNI_FALSE;
    }
    const char *colon=strchr(fp,':');
    if(!colon || strlen(colon+1)!=64 ||
       (strncmp(fp,"us.v80:",7)!=0 && strncmp(fp,"pal.v80:",8)!=0)) {
        (*env)->ReleaseStringUTFChars(env,fingerprint,fp); return JNI_FALSE;
    }
    MdkrMatchManifestV1 *m=&launch.match.manifest;
    m->match_epoch=(uint32_t)matchEpoch;
    m->protocol_version=MDKR_SESSION_PROTOCOL_VERSION;
    memcpy(m->build_id,"GB-NATIVE-2P-001",16);
    for(unsigned i=0;i<32;i++) {
        int byte=hex_byte(colon[1+i*2],colon[2+i*2]);
        if(byte<0) { (*env)->ReleaseStringUTFChars(env,fingerprint,fp); return JNI_FALSE; }
        m->gameplay_digest[i]=(uint8_t)byte;
    }
    m->slot_owner[0]=UINT64_C(0x47424c4f43414c31);
    m->slot_owner[1]=UINT64_C(0x47424c4f43414c32);
    m->rng_seed=(uint64_t)seed;
    m->track_id=(uint16_t)track;
    m->rom_revision=strncmp(fp,"pal.v80:",8)==0 ? MDKR_ROM_EU_11 : MDKR_ROM_US_11;
    m->cadence_hz=m->rom_revision==MDKR_ROM_EU_11 ? 25 : 30;
    m->slot_count=2;
    m->rules=MDKR_MATCH_RULES_STANDARD_RACE;
    /* The level table belongs to the engine thread; the pending installer
     * resolves the ROM's actual mask before validating the descriptor. */
    m->vehicle_mask=7;
    m->input_delay=0;
    (*env)->ReleaseStringUTFChars(env,fingerprint,fp);
    launch.version=MDKR_SESSION_LAUNCH_V3_VERSION;
    launch.size=sizeof(launch);
    launch.match.version=MDKR_MATCH_LAUNCH_DESCRIPTOR_VERSION;
    launch.match.selections[0]=(MdkrMatchSeatSelectionV1){1,(uint8_t)firstCharacter,(uint8_t)firstVehicle};
    launch.match.selections[1]=(MdkrMatchSeatSelectionV1){1,(uint8_t)secondCharacter,(uint8_t)secondVehicle};
    for(unsigned i=2;i<MDKR_MATCH_SLOTS;i++)
        launch.match.selections[i]=(MdkrMatchSeatSelectionV1){0,MDKR_MATCH_NO_CHARACTER,MDKR_MATCH_NO_VEHICLE};
    launch.local_slot_mask=launch.viewport_slot_mask=(uint8_t)(1u<<localSlot);
    pthread_mutex_lock(&lock);
    if(preparing || active || !atomic_load(&selection_started)) {
        pthread_mutex_unlock(&lock);return JNI_FALSE;
    }
    pending_launch=launch;preparing=1;preparation_complete=0;preparation_ok=0;pending_is_online=0;
    struct timespec deadline;
    clock_gettime(CLOCK_REALTIME,&deadline);deadline.tv_sec+=12;
    while(!preparation_complete && atomic_load(&menu_connected)) {
        if(pthread_cond_timedwait(&changed,&lock,&deadline)!=0)break;
    }
    bool ok=preparation_complete && preparation_ok;
    preparing=0;
    pthread_mutex_unlock(&lock);
    return ok?JNI_TRUE:JNI_FALSE;
}
JNIEXPORT jintArray JNICALL Java_org_goldenballoon_mobile_NativeRoom_nextInput(
    JNIEnv *env,jclass cls) {
    (void)cls;
    jint data[4];
    pthread_mutex_lock(&lock);
    if(!active || tail==head) { pthread_mutex_unlock(&lock); return NULL; }
    Outbound frame=outbound[tail++ % QUEUE_SIZE];
    data[0]=(jint)frame.tick;data[1]=frame.sample.buttons;
    data[2]=frame.sample.stick_x;data[3]=frame.sample.stick_y;
    pthread_mutex_unlock(&lock);
    jintArray out=(*env)->NewIntArray(env,4);
    if(out)(*env)->SetIntArrayRegion(env,out,0,4,data);
    return out;
}
JNIEXPORT jboolean JNICALL Java_org_goldenballoon_mobile_NativeRoom_acceptInput(
    JNIEnv *env,jclass cls,jint tick,jint buttons,jint x,jint y) {
    (void)env;(void)cls;
    if(tick<=0 || buttons<0 || buttons>65535 || x< -80 || x>80 || y< -80 || y>80)
        return JNI_FALSE;
    MdkrPadSample sample={(uint16_t)buttons,(int8_t)x,(int8_t)y,1};
    pthread_mutex_lock(&lock);
    MdkrMatchTransportIngressResult result=active && !disconnected ?
        mdkr_match_transport_receive(&transport,epoch,(uint8_t)(1u<<remote_slot),
                                     remote_slot,(uint32_t)tick,&sample) : MDKR_MATCH_INGRESS_INVALID;
    if(result==MDKR_MATCH_INGRESS_ACCEPTED || result==MDKR_MATCH_INGRESS_CORRECTED || result==MDKR_MATCH_INGRESS_DUPLICATE) {
        if((uint32_t)tick>remote_through[remote_slot]) remote_through[remote_slot]=(uint32_t)tick;
        pthread_cond_broadcast(&changed);
    }
    pthread_mutex_unlock(&lock);
    return result==MDKR_MATCH_INGRESS_ACCEPTED || result==MDKR_MATCH_INGRESS_DUPLICATE;
}

/* V4 Internet path: reuse the exact native match/session transport used by
 * V3.2 local multiplayer.  Only the carrier differs (AemuPostoffice relay).
 * Each phone owns exactly one canonical seat AND exactly one viewport, so no
 * split-screen is rendered on any endpoint. */
int mdkr_android_native_match_online_active(void) {
    return atomic_load(&online_transport_mode) && atomic_load(&active);
}

void mdkr_android_native_match_online_set_delay(unsigned ticks) {
    if (ticks < ONLINE_LOOKAHEAD_MIN) ticks = ONLINE_LOOKAHEAD_MIN;
    if (ticks > ONLINE_LOOKAHEAD_MAX) ticks = ONLINE_LOOKAHEAD_MAX;
    atomic_store(&online_lookahead_ticks, ticks);
}

unsigned mdkr_android_native_match_online_bot_count(void) {
    return atomic_load(&online_bot_count);
}

int mdkr_android_native_match_online_request(
    uint32_t match_epoch, uint64_t seed, uint16_t track, unsigned slot_count,
    unsigned bot_count, unsigned local_canonical_slot, const uint64_t owners[MDKR_MATCH_SLOTS],
    const uint8_t characters[MDKR_MATCH_SLOTS],
    const uint8_t vehicles[MDKR_MATCH_SLOTS]) {
    MdkrSessionLaunchV3 launch;
    if (match_epoch==0u || slot_count<2u || slot_count>MDKR_MATCH_SLOTS ||
        bot_count > 6u - slot_count || local_canonical_slot>=slot_count || owners==NULL || characters==NULL ||
        vehicles==NULL || track>65u) return 0;
    memset(&launch,0,sizeof(launch));
    launch.version=MDKR_SESSION_LAUNCH_V3_VERSION;
    launch.size=sizeof(launch);
    launch.match.version=MDKR_MATCH_LAUNCH_DESCRIPTOR_VERSION;
    MdkrMatchManifestV1 *m=&launch.match.manifest;
    m->match_epoch=match_epoch;
    m->protocol_version=MDKR_SESSION_PROTOCOL_VERSION;
    memcpy(m->build_id,"GB-V4-NATIVE-WAN",16);
    /* All supported V3.2 Android builds execute the same authored online race
     * payload.  The compatibility digest is deliberately a stable non-zero
     * protocol identity; the launcher already validates the ROM before Play. */
    static const uint8_t digest[32]={
        0x47,0x42,0x56,0x34,0x2d,0x4e,0x41,0x54,0x49,0x56,0x45,0x2d,0x57,0x41,0x4e,0x31,
        0x47,0x42,0x56,0x34,0x2d,0x4e,0x41,0x54,0x49,0x56,0x45,0x2d,0x57,0x41,0x4e,0x31};
    memcpy(m->gameplay_digest,digest,sizeof(digest));
    for(unsigned i=0;i<slot_count;i++) {
        if(owners[i]==0u || characters[i]>=10u || vehicles[i]>2u) return 0;
        m->slot_owner[i]=owners[i];
        launch.match.selections[i]=(MdkrMatchSeatSelectionV1){1,characters[i],vehicles[i]};
    }
    for(unsigned i=slot_count;i<MDKR_MATCH_SLOTS;i++)
        launch.match.selections[i]=(MdkrMatchSeatSelectionV1){0,MDKR_MATCH_NO_CHARACTER,MDKR_MATCH_NO_VEHICLE};
    m->rng_seed=seed;
    m->track_id=track;
    /* Online epochs use the existing NTSC identity override, giving every
     * endpoint the same 30 Hz authored cadence even when the loaded ROM is PAL. */
    m->rom_revision=MDKR_ROM_US_11;
    m->cadence_hz=30u;
    m->slot_count=(uint8_t)slot_count;
    m->rules=MDKR_MATCH_RULES_STANDARD_RACE;
    m->vehicle_mask=7u;
    /* Local input is never intentionally delayed on WAN. Remote peers may
     * predict this tick and repair it through rollback when the real packet
     * arrives. This keeps controller feel identical to local play. */
    m->input_delay=0u;
    launch.local_slot_mask=launch.viewport_slot_mask=(uint8_t)(1u<<local_canonical_slot);

    pthread_mutex_lock(&lock);
    if(preparing || atomic_load(&active)) { pthread_mutex_unlock(&lock); return 0; }
    atomic_store(&online_bot_count, bot_count);
    atomic_store(&launch_failed,0);
    pending_launch=launch;
    preparing=1; preparation_complete=0; preparation_ok=0;
    pending_is_online=1;
    local_slot=(int)local_canonical_slot;
    atomic_store(&selection_started,1);
    pthread_cond_broadcast(&changed);
    pthread_mutex_unlock(&lock);
    return 1;
}

int mdkr_android_native_match_online_accept(
    unsigned canonical_slot, uint32_t tick, uint16_t buttons, int8_t x, int8_t y) {
    if(canonical_slot>=MDKR_MATCH_SLOTS || tick==0u || x< -80 || x>80 || y< -80 || y>80)
        return 0;
    MdkrPadSample sample={buttons,x,y,1};
    pthread_mutex_lock(&lock);
    const uint8_t bit=(uint8_t)(1u<<canonical_slot);
    MdkrMatchTransportIngressResult result =
        active && !disconnected && atomic_load(&online_transport_mode) ?
        mdkr_match_transport_receive(&transport,epoch,bit,canonical_slot,tick,&sample) :
        MDKR_MATCH_INGRESS_INVALID;
    if(result==MDKR_MATCH_INGRESS_ACCEPTED || result==MDKR_MATCH_INGRESS_CORRECTED ||
       result==MDKR_MATCH_INGRESS_DUPLICATE) {
        if(tick>remote_through[canonical_slot]) remote_through[canonical_slot]=tick;
        pthread_cond_broadcast(&changed);
    }
    pthread_mutex_unlock(&lock);
    return result==MDKR_MATCH_INGRESS_ACCEPTED || result==MDKR_MATCH_INGRESS_CORRECTED ||
           result==MDKR_MATCH_INGRESS_DUPLICATE;
}


int mdkr_android_native_match_online_drop_propose(unsigned canonical_slot, uint32_t *activation_tick) {
    if (activation_tick == NULL || canonical_slot >= MDKR_MATCH_SLOTS) return 0;
    pthread_mutex_lock(&lock);
    if (!active || disconnected || !atomic_load(&online_transport_mode) ||
        (transport.remote_slot_mask & (uint8_t)(1u << canonical_slot)) == 0u) {
        pthread_mutex_unlock(&lock);
        return 0;
    }
    uint32_t tick = 0u;
    /* Two authored ticks of lead leave enough time for the reliable relay to
     * deliver the decision to survivors without pausing the local renderer. */
    int ok = mdkr_match_drop_finalisation_tick(&transport, canonical_slot, 2u, &tick);
    if (ok) {
        MdkrMatchTakeoverResult r = mdkr_match_transport_schedule_ai_takeover(
            &transport, epoch, canonical_slot, tick);
        ok = r == MDKR_MATCH_TAKEOVER_ACCEPTED || r == MDKR_MATCH_TAKEOVER_DUPLICATE;
    }
    if (ok) {
        *activation_tick = tick;
        /* A scheduled takeover is sufficient for the drain: this seat no
         * longer needs a future remote confirmation to keep progressing. */
        if (tick > remote_through[canonical_slot]) remote_through[canonical_slot] = tick;
        pthread_cond_broadcast(&changed);
    }
    pthread_mutex_unlock(&lock);
    return ok;
}

int mdkr_android_native_match_online_drop_apply(unsigned canonical_slot, uint32_t activation_tick) {
    if (canonical_slot >= MDKR_MATCH_SLOTS || activation_tick == 0u) return 0;
    pthread_mutex_lock(&lock);
    if (!active || disconnected || !atomic_load(&online_transport_mode)) {
        pthread_mutex_unlock(&lock);
        return 0;
    }
    MdkrMatchTakeoverResult r = mdkr_match_transport_schedule_ai_takeover(
        &transport, epoch, canonical_slot, activation_tick);
    int ok = r == MDKR_MATCH_TAKEOVER_ACCEPTED || r == MDKR_MATCH_TAKEOVER_DUPLICATE;
    if (ok) {
        if (activation_tick > remote_through[canonical_slot]) remote_through[canonical_slot] = activation_tick;
        pthread_cond_broadcast(&changed);
    }
    pthread_mutex_unlock(&lock);
    return ok;
}
int mdkr_android_native_match_online_next_input(
    uint32_t *tick, uint16_t *buttons, int8_t *x, int8_t *y) {
    if(!tick || !buttons || !x || !y) return 0;
    pthread_mutex_lock(&lock);
    if(!active || !atomic_load(&online_transport_mode) || tail==head) {
        pthread_mutex_unlock(&lock); return 0;
    }
    Outbound frame=outbound[tail++ % QUEUE_SIZE];
    *tick=frame.tick; *buttons=frame.sample.buttons;
    *x=frame.sample.stick_x; *y=frame.sample.stick_y;
    pthread_mutex_unlock(&lock);
    return 1;
}

void mdkr_android_native_match_online_stop(void) {
    pthread_mutex_lock(&lock);
    disconnected=1; active=0; preparing=0; preparation_complete=1; preparation_ok=0;
    menu_launch_pending=0; pending_is_online=0;
    memset(remote_through,0,sizeof(remote_through));
    atomic_store(&online_bot_count,0u);
    pthread_cond_broadcast(&changed);
    pthread_mutex_unlock(&lock);
    atomic_store(&online_transport_mode,0);
    atomic_store(&match_started,0);
    atomic_store(&selection_started,0);
    mdkr_match_input_runtime_clear();
    mdkr_net_roster_runtime_clear();
}

JNIEXPORT void JNICALL Java_org_goldenballoon_mobile_NativeRoom_stopNative(
    JNIEnv *env,jclass cls) {
    (void)env;(void)cls;
    atomic_store(&menu_connected,0);
    if(!atomic_load(&match_started))atomic_store(&retire_pending,1);
    pthread_mutex_lock(&lock);disconnected=1;pthread_cond_broadcast(&changed);
    pthread_mutex_unlock(&lock);
    atomic_store(&selection_started,0);
}
