/* ROM-free native Vulkan renderer integration. Compile against SDL2/Vulkan
 * headers, run on a Vulkan-capable X11 test display. Exercises production code
 * and reads its presented pixels through X11, without mocking Vulkan calls. */
#include <assert.h>
#include <SDL.h>
#include <SDL_syswm.h>
#include <X11/Xlib.h>
#include <X11/Xutil.h>
#include "../platform/fast3d/gfx_vulkan.c"
SDL_Window *g_sdlWindow;
uint64_t g_surfaceFrameCounter;
struct GfxDimensions gfx_current_dimensions={640,480,4.0f/3},gfx_output_dimensions={640,480,4.0f/3};
static unsigned channel(unsigned long p,unsigned long mask){while(mask&&!(mask&1)){mask>>=1;p>>=1;}return mask?(unsigned)((p&mask)*255/mask):0;}
static void pixel(int x,int y,unsigned expectedR,unsigned expectedG,unsigned expectedB){
    vQueueWaitIdle(queue);SDL_Delay(15);SDL_PumpEvents();
    SDL_SysWMinfo info;SDL_VERSION(&info.version);assert(SDL_GetWindowWMInfo(g_sdlWindow,&info));
    XSync(info.info.x11.display,False);
    XImage *im=XGetImage(info.info.x11.display,info.info.x11.window,x,y,1,1,AllPlanes,ZPixmap);assert(im);
    unsigned long p=XGetPixel(im,0,0);unsigned r=channel(p,im->red_mask),g=channel(p,im->green_mask),b=channel(p,im->blue_mask);
    fprintf(stderr,"pixel %d,%d = %u,%u,%u expected=%u,%u,%u\n",x,y,r,g,b,expectedR,expectedG,expectedB);
    assert(abs((int)r-(int)expectedR)<8&&abs((int)g-(int)expectedG)<8&&abs((int)b-(int)expectedB)<8);XDestroyImage(im);
}
static void quad(uint64_t id,uint32_t flags,float red,float green,float blue){
    struct ShaderProgram *p=lookupShader(id,flags);if(!p)p=createShader(id,flags);loadShader(p);
    float xy[6][2]={{-1,-1},{1,-1},{1,1},{-1,-1},{1,1},{-1,1}},buf[128];size_t n=0;
    for(unsigned i=0;i<6;i++){
        buf[n++]=xy[i][0];buf[n++]=xy[i][1];buf[n++]=0;buf[n++]=1;
        for(unsigned t=0;t<2;t++)if(p->features.used_textures[t]){buf[n++]=(xy[i][0]+1)/2;buf[n++]=(xy[i][1]+1)/2;}
        for(int j=0;j<p->features.num_inputs;j++){buf[n++]=red;buf[n++]=green;buf[n++]=blue;if(p->features.opt_alpha)buf[n++]=1;}
    }
    setDepth(false,false,false,false,0);setBlend(GFX_BLEND_DISABLED);draw(buf,n,2);
}
static void begin(void){for(unsigned i=0;i<5;i++){SDL_PumpEvents();if(startFrame())return;SDL_Delay(10);}assert(!"no frame acquired");}
int main(void){
    if(SDL_Init(SDL_INIT_VIDEO)!=0){fprintf(stderr,"SDL init: %s\n",SDL_GetError());return 2;}
    g_sdlWindow=SDL_CreateWindow("Vulkan native regression",0,0,640,480,SDL_WINDOW_VULKAN|SDL_WINDOW_RESIZABLE);if(!g_sdlWindow)fprintf(stderr,"SDL: %s\n",SDL_GetError());assert(g_sdlWindow);
    assert(initWithWhite());
    begin();quad(UINT64_C(0x1000),0,0,1,0);endFrame();pixel(320,240,0,255,0);
    // Upload and sample both texture tiles: second-tile upload must not replace tile zero.
    uint32_t a=newTexture(),b=newTexture();uint8_t red[4]={255,0,0,255},blue[4]={0,0,255,255};
    selectTexture(0,a);assert(uploadTexture(red,1,1));selectTexture(1,b);assert(uploadTexture(blue,1,1));
    begin();quad(UINT64_C(0x8000),0,0,0,0);endFrame();pixel(320,240,255,0,0);
    begin();quad(UINT64_C(0xa000),0,0,0,0);endFrame();pixel(320,240,0,0,255);
    // A render scale must fill the entire output, rather than the upper corner.
    gfx_current_dimensions.width=320;gfx_current_dimensions.height=240;
    begin();quad(UINT64_C(0x1000),0,1,1,0);endFrame();pixel(600,430,255,255,0);
    // Resize and recreate swapchain; output/render dimensions differ by 2x.
    SDL_SetWindowSize(g_sdlWindow,800,600);SDL_Delay(30);SDL_PumpEvents();
    gfx_output_dimensions.width=800;gfx_output_dimensions.height=600;
    gfx_current_dimensions.width=400;gfx_current_dimensions.height=300;resize();
    begin();quad(UINT64_C(0x1000),0,1,0,1);endFrame();pixel(740,550,255,0,255);
    // Deferred deletion and re-upload while a frame has recorded texture draws.
    begin();quad(UINT64_C(0x8000),0,0,0,0);selectTexture(0,a);assert(uploadTexture(blue,1,1));deleteTexture(b);endFrame();
    begin();quad(UINT64_C(0x8000),0,0,0,0);endFrame();pixel(400,300,0,0,255);
    // Flushing a coherent allocation is legal and exercises the noncoherent
    // upload path's whole-allocation range/alignment on the real Vulkan driver.
    vertices.coherent=false;
    begin();quad(UINT64_C(0x1000),0,0,1,1);endFrame();pixel(400,300,0,255,255);
    assert(health==GFX_RENDERING_READY);shutdown();SDL_DestroyWindow(g_sdlWindow);SDL_Quit();
    puts("PASS: native Vulkan pixels, both texture tiles, render scale, resize, deferred texture lifetime and shutdown.");return 0;
}
