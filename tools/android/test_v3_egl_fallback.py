#!/usr/bin/env python3
"""Production SDL function tested with injected failures; not a GPU device test."""
from pathlib import Path
import re, subprocess, tempfile
root=Path(__file__).resolve().parents[2]
s=(root/'platform/platform_sdl_min.c').read_text();s=s[s.index('static int sdl_init_gl('):];s=s[:s.index('\n#endif /* !__EMSCRIPTEN__ */')]
constants=sorted(set(re.findall(r'\b(?:SDL_GL_[A-Z_]+|SDL_WINDOW[A-Z_]+|GL_[A-Z_]+)\b',s)))
preamble='''#define _POSIX_C_SOURCE 200809L
#define __ANDROID__ 1
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <stdbool.h>
#include <assert.h>
typedef unsigned Uint32; typedef int GLint; typedef unsigned GLenum;
static void *s_window,*g_sdlWindow,*s_glctx;
static int s_initialWindowWidth=640,s_initialWindowHeight=480,s_glReady;
static int scenario,minor,windows,destroys,contexts,deletes,profile,angle;
#define MDKR_BRAND_NAME "test"
#define MDKR_VIDEO_MSAA 1
#define MDKR_VIDEO_RENDER_SCALE 2
typedef struct {int key;const char *value;} MdkrVideoRuntimeChange;
#define gb_android_log(...) ((void)0)
'''
preamble+='\n'.join(f'#define {k} {i+1}' for i,k in enumerate(constants))+'\n'
preamble+='''
static int gb_gl_load(void){return 1;}
static int SDL_setenv(const char *k,const char *v,int o){if(!strcmp(k,"SDL_VIDEO_GL_DRIVER"))angle=strstr(v,"gbangle")!=NULL;return 0;}
static void SDL_GL_SetAttribute(int a,int v){if(a==SDL_GL_CONTEXT_MINOR_VERSION)minor=v;}
static void *SDL_CreateWindow(const char *s,int a,int b,int c,int d,Uint32 f){windows++;if(scenario==1&&minor==2)return NULL;return (void *)1;}
static void *SDL_GL_CreateContext(void *w){contexts++;if(scenario==3||(scenario==2&&minor>=1)||(scenario==5&&angle))return NULL;return (void *)2;}
static void SDL_DestroyWindow(void *w){assert(w);destroys++;}
static void SDL_GL_DeleteContext(void *w){assert(w);deletes++;}
static const char *SDL_GetError(void){return "injected EGL failure";}
static void glGetIntegerv(GLenum n,GLint *v){*v=n==GL_MAJOR_VERSION?(scenario==4?2:3):minor;}
static const unsigned char *glGetString(GLenum n){return (const unsigned char *)(n==GL_RENDERER?"PowerVR test":"test");}
static void sdl_apply_gl_present_policy(void){}
static int mdkr_video_config_runtime_set_many(const MdkrVideoRuntimeChange *c,int n){assert(n==1&&c[0].key==MDKR_VIDEO_MSAA&&!strcmp(c[0].value,"0"));profile++;return 0;}
'''
main='''
int main(void){
for(scenario=0;scenario<=5;scenario++){
s_window=g_sdlWindow=s_glctx=NULL;windows=destroys=contexts=deletes=profile=s_glReady=0;
setenv("GB_GLES_MINOR",scenario==2?"1":scenario==0?"0":"2",1);
setenv("GB_GLES_DEPTH","16",1);
setenv("GB_ANGLE",scenario==5?"1":"0",1);
int result=sdl_init_gl(0);
if(scenario==5){assert(result==0&&windows==7&&destroys==6&&!angle&&profile==1);continue;}
if(scenario<3){assert(result==0&&s_glctx&&s_window&&s_glReady&&profile==1);
if(scenario==0)assert(windows==1&&minor==0);
if(scenario==1)assert(windows==3&&contexts==1&&minor==0);
if(scenario==2)assert(windows==5&&destroys==4&&minor==0);
}else{assert(result==-1&&!s_glctx&&!s_window&&!g_sdlWindow&&!s_glReady);assert(windows==6&&destroys==6&&profile==0);if(scenario==4)assert(deletes==6);}}
puts("PASS: tested GLES3.0 first, window failure, tested GLES3.1 fallback to GLES3.0, all failures, reject GLES2, ANGLE failure -> native GLES; cleanup and PowerVR profile.");}
'''
with tempfile.TemporaryDirectory() as tmp:
 c=Path(tmp)/'test.c';exe=Path(tmp)/'test';c.write_text(preamble+s+main)
 subprocess.run(['cc','-std=c11',str(c),'-o',str(exe)],check=True);subprocess.run([str(exe)],check=True)
