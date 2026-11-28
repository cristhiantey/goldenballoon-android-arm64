#ifndef MDKR_ANDROID_OUTPUT_H
#define MDKR_ANDROID_OUTPUT_H
#include "android_bridge.h"
void mdkr_android_set_options(int menu, int hud, int haptics, int limiter);
uint64_t mdkr_android_frame_count(void);
int mdkr_android_rumble_value(void);
void mdkr_android_remote_update(int port, int buttons, int x, int y, int active, uint64_t now);
int mdkr_android_remote_read(int port, uint16_t *buttons, int8_t *x, int8_t *y, uint64_t now);
#endif
