#include "display_config.h"
#include <assert.h>
#include <math.h>
#include <stdio.h>
static int near(float a,float b){return fabsf(a-b)<0.02f;}
int main(void) {
    unsigned sizes[][2]={{2400,1080},{1920,1080},{2560,1600},{1080,2400},{800,600}};
    mdkr_display_set_widescreen("0"); /* Old saved stretch preference. */
    mdkr_display_set_aspect("4:3");
    assert(mdkr_display_widescreen_enabled());
    for(unsigned i=0;i<sizeof(sizes)/sizeof(sizes[0]);i++) {
        mdkr_display_set_dimensions(sizes[i][0],sizes[i][1]);
        mdkr_display_set_android_auto_fit(1);
        MdkrDisplayLayout a=mdkr_display_layout();
        assert(!a.legacy_stretch);
        assert(near(a.presentation_aspect,fmaxf(.5f,fminf(4.f,(float)sizes[i][0]/sizes[i][1]))));
        assert(near(a.safe.width/a.safe.height,4.f/3.f));
        assert(a.safe.x>=0 && a.safe.y>=0);
        assert(a.safe.x+a.safe.width<=sizes[i][0]+.02f);
        assert(a.safe.y+a.safe.height<=sizes[i][1]+.02f);
        uint64_t before=mdkr_display_config_generation();
        mdkr_display_set_android_auto_fit(0);
        assert(mdkr_display_config_generation()!=before);
        MdkrDisplayLayout fixed=mdkr_display_layout();
        assert(!fixed.legacy_stretch && near(fixed.presentation_aspect,4.f/3.f));
    }
    puts("PASS: automatic fit, 4:3 safe region, fixed letterboxing and old stretch preference across five screen sizes.");
}
