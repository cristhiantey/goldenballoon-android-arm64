#ifndef MDKR_ANDROID_BRIDGE_H
#define MDKR_ANDROID_BRIDGE_H
#include <stdint.h>
#if defined(__ANDROID__)
#include "v4_online_client.h"
#endif
void mdkr_android_read_touch(uint16_t *buttons, int8_t *x, int8_t *y);
void mdkr_android_settings_pump(void);
int mdkr_android_native_magic_cheats(uint32_t set_mask, uint32_t clear_mask);
int mdkr_android_menu_open(void);
int mdkr_android_hide_hud(void);
int mdkr_android_phone_haptics(void);
int mdkr_android_multiplayer_menu_enabled(void);
void mdkr_android_rumble(int strength);
void mdkr_android_presented(void);
int mdkr_android_read_remote(int port, uint16_t *buttons, int8_t *x, int8_t *y);
void mdkr_android_online_remote_update(int port, int buttons, int x, int y, int active);
int mdkr_android_request_local_room(int action);
int mdkr_android_native_quick_match_start(int players, int region_index);
void mdkr_android_native_quick_match_cancel(void);
void mdkr_android_native_quick_match_save_settings(int players, int region_index);
void mdkr_android_native_quick_match_get_settings(int *players, int *region_index);
void mdkr_android_native_quick_match_get_status(int *state, int *seconds_remaining, int *players, int *max_players, char *message, unsigned message_size);
void mdkr_android_audio_process(int16_t *samples, unsigned frames, unsigned channels);
#endif
