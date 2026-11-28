#include "android/android_output.h"
#include <assert.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
int main(void) {
    uint16_t buttons=0; int8_t x=0,y=0;
    mdkr_android_set_options(0,0,1,0);
    assert(!mdkr_android_menu_open() && !mdkr_android_phone_haptics());
    int16_t bypass[]={32767,-32768,100,-100};
    int16_t original[4];memcpy(original,bypass,sizeof bypass);
    mdkr_android_audio_process(bypass,2,2);
    assert(!memcmp(bypass,original,sizeof bypass));
    mdkr_android_set_options(0,1,1,1);
    assert(mdkr_android_hide_hud());
    mdkr_android_rumble(40000);assert(mdkr_android_rumble_value()==0);
    mdkr_android_set_options(1,1,1,1);assert(mdkr_android_rumble_value()==0);
    assert(mdkr_android_menu_open());
    mdkr_android_presented();mdkr_android_presented();assert(mdkr_android_frame_count()==2);
    mdkr_android_remote_update(1,0x8000,-80,80,1,1000);
    assert(mdkr_android_remote_read(1,&buttons,&x,&y,1500));
    assert(buttons==0x8000 && x==-80 && y==80);
    assert(mdkr_android_remote_read(1,&buttons,&x,&y,1501));
    assert(!buttons && !x && !y);
    mdkr_android_remote_update(1,0xffff,81,0,1,1600);
    mdkr_android_remote_read(1,&buttons,&x,&y,1600);assert(!buttons);
    mdkr_android_remote_update(1,0,0,0,0,1700);
    assert(!mdkr_android_remote_read(1,&buttons,&x,&y,1700));
    mdkr_android_remote_update(0,0xffff,0,0,1,2000);
    /* Online canonical seat zero is valid, just like the remaining seats. */
    assert(mdkr_android_remote_read(0,&buttons,&x,&y,2000));
    assert(buttons==0xffff && x==0 && y==0);
    assert(!mdkr_android_remote_read(4,&buttons,&x,&y,2000));
    int16_t peak[]={32767,-32768,15000,-15000,0,0};
    mdkr_android_audio_process(peak,3,2);
    for(int i=0;i<6;i++) assert(abs(peak[i])<=22001);
    assert(peak[2]==-peak[3] && peak[4]==0 && peak[5]==0);
    /* Turning the limiter off after a loud transient must discard the smoothed
     * gain state; otherwise later audio stays quieter even though the option is off. */
    int16_t bypassAfterLimiter[]={32767,-32768};
    int16_t bypassAfterLimiterOriginal[2];
    memcpy(bypassAfterLimiterOriginal,bypassAfterLimiter,sizeof bypassAfterLimiter);
    mdkr_android_set_options(0,0,1,0);
    mdkr_android_audio_process(bypassAfterLimiter,1,2);
    assert(!memcmp(bypassAfterLimiter,bypassAfterLimiterOriginal,sizeof bypassAfterLimiter));
    for(int i=0;i<20000;i++) {
        int16_t sample[]={1000,-1000};mdkr_android_audio_process(sample,1,2);
        assert(abs(sample[0])<=1000 && sample[0]==-sample[1]);
    }
    mdkr_android_audio_process(NULL,20,2);
    puts("android_output: PASS (flags, rumble, real frames, input timeout, PCM limiter)");
}
