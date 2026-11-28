/* Portable Android output policy; exercised without a ROM, GPU or JNI. */
#include "android_output.h"
#include <stdatomic.h>
#include <pthread.h>
#include <math.h>
static _Atomic int menu_open = 0, hide_hud = 0, phone_haptics = 0, rumble_strength = 0;
static _Atomic int limiter_enabled = 1;
static _Atomic uint64_t presented;
typedef struct { uint32_t state; uint64_t received; int present; } RemoteState;
static RemoteState remote[4];
static pthread_mutex_t remote_lock = PTHREAD_MUTEX_INITIALIZER;

int mdkr_android_menu_open(void) { return atomic_load(&menu_open); }
int mdkr_android_hide_hud(void) { return atomic_load(&hide_hud); }
int mdkr_android_phone_haptics(void) { return atomic_load(&phone_haptics); }
void mdkr_android_rumble(int strength) { (void)strength; atomic_store(&rumble_strength, 0); }
void mdkr_android_presented(void) { atomic_fetch_add(&presented, 1); }


void mdkr_android_set_options(int menu, int hud, int haptics, int limiter) {
    atomic_store(&menu_open, menu); atomic_store(&hide_hud, hud);
    (void)haptics; atomic_store(&phone_haptics, 0); atomic_store(&limiter_enabled, limiter);
    if (menu || !haptics) atomic_store(&rumble_strength, 0);
}
uint64_t mdkr_android_frame_count(void) { return atomic_load(&presented); }
int mdkr_android_rumble_value(void) { return atomic_load(&rumble_strength); }
void mdkr_android_remote_update(int port, int buttons, int x, int y, int active, uint64_t now) {
    if (port < 0 || port > 3 || buttons < 0 || buttons > 65535 || x < -80 || x > 80 || y < -80 || y > 80) return;
    pthread_mutex_lock(&remote_lock);
    remote[port] = (RemoteState){(uint16_t)buttons | ((uint32_t)(uint8_t)x << 16) | ((uint32_t)(uint8_t)y << 24), now, active};
    pthread_mutex_unlock(&remote_lock);
}
int mdkr_android_remote_read(int port, uint16_t *buttons, int8_t *x, int8_t *y, uint64_t now) {
    if (port < 0 || port > 3) return 0;
    pthread_mutex_lock(&remote_lock);
    RemoteState r = remote[port];
    pthread_mutex_unlock(&remote_lock);
    /* Timeout releases buttons, but keeps an authenticated idle seat connected.
     * A disconnect packet explicitly removes it. */
    uint32_t state = now - r.received <= 500 ? r.state : 0;
    *buttons = (uint16_t)state; *x = (int8_t)(state >> 16); *y = (int8_t)(state >> 24);
    return r.present;
}
void mdkr_android_audio_process(int16_t *samples, unsigned frames, unsigned channels) {
    /* Stereo-linked, attenuation-only peak guard. It cannot undo upstream
     * clipping and does not claim to repair an unmeasured boost-specific bug. */
    static float gain = 1.0f;
    if (!samples || !channels) return;
    const int enabled = atomic_load(&limiter_enabled);
    /* A disabled limiter is a true bypass. Reset its gain state as well, so
     * toggling it off cannot leave a previous peak reduction on later audio. */
    if (!enabled) { gain = 1.0f; return; }
    for (unsigned f = 0; f < frames; ++f) {
        float peak = 0;
        for (unsigned c = 0; c < channels; ++c) {
            float a = fabsf((float)samples[f * channels + c]); if (a > peak) peak = a;
        }
        float target = enabled && peak > 22000.0f ? 22000.0f / peak : 1.0f;
        gain = target < gain ? target : gain + (target - gain) * 0.00015f;
        for (unsigned c = 0; c < channels; ++c) samples[f * channels + c] = (int16_t)(samples[f * channels + c] * gain);
    }
}
