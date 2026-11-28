#include "gfx_render_scale.h"
#include <assert.h>
#include <stdio.h>
float g_pcRenderScale;
int main(void){unsigned w,h;g_pcRenderScale=.5f;gfx_render_scaled_dimensions(2400,1080,4096,&w,&h);assert(w==1200&&h==540);g_pcRenderScale=.75f;gfx_render_scaled_dimensions(1920,1080,4096,&w,&h);assert(w==1440&&h==810);g_pcRenderScale=.1f;assert(gfx_effective_render_scale()==.5f);puts("PASS: Android internal resolution 0.5x/0.75x without changing output dimensions.");}
