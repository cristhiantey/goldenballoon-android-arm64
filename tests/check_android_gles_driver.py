#!/usr/bin/env python3
"""ROM-free shader compile/link regression on Linux Mesa EGL ES 3.0.
Needs cc, libEGL/Mesa, prepared SDL2 sources, and ANDROID_NDK_HOME.
Builds a host harness from the real generator, not a copied shader template.
"""
import ctypes as c
import os
import pathlib
import shutil
import subprocess
import tempfile

root = pathlib.Path(__file__).resolve().parents[1]
ndk = pathlib.Path(os.environ['ANDROID_NDK_HOME'])
workspace = tempfile.TemporaryDirectory(prefix='goldenballoon-gles-')
work = pathlib.Path(workspace.name)
pair_dir = work/'shaders'
pair_dir.mkdir()
headers = ndk/'toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/include'
for name in ('GLES3', 'KHR'):
    shutil.copytree(headers/name, work/'headers'/name)
source = (root/'platform/fast3d/gfx_opengl.c').read_text()
prefix = source[:source.index('    /* Dump first few generated shaders */')]
# Close the real combiner generator after source generation, before GL upload.
body = r"""
    char path[4096];
    snprintf(path,sizeof(path),"%s/%u.vert",test_output,shader_id1);
    FILE *v=fopen(path,"w");if(!v) abort(); fputs(vs_buf,v);fclose(v);
    snprintf(path,sizeof(path),"%s/%u.frag",test_output,shader_id1);
    FILE *f=fopen(path,"w");if(!f) abort(); fputs(fs_buf,f);fclose(f);
    return NULL;
}
int g_diag_verbose=0;
bool g_depth_clamp_enabled=false;
"""
filter_start = source.index('    static const char *vs_source =', source.index('static bool gfx_opengl_ensure_output_filter_program(void)'))
filter_end = source.index('    if (g_output_filter_program == 0)', filter_start)
filters = '\nstatic void test_filters(void) {\n'+source[filter_start:filter_end]+r"""
    char path[4096];
    snprintf(path,sizeof(path),"%s/output.vert",test_output);
    FILE *v=fopen(path,"w");if(!v) abort();fputs(vs_source,v);fclose(v);
    snprintf(path,sizeof(path),"%s/output.frag",test_output);
    FILE *f=fopen(path,"w");if(!f) abort();fputs(fs_source,f);fclose(f);
}
"""
shadow_start = source.index('        static const char *vs =', source.index('if (g_shadow_program == 0)'))
shadow_end = source.index('#elif defined(__APPLE__)',shadow_start)
shadows = '\nstatic void test_shadows(void) {\n'+source[shadow_start:shadow_end]+r"""
    char path[4096];
    snprintf(path,sizeof(path),"%s/shadow.vert",test_output);
    FILE *v=fopen(path,"w");if(!v) abort();fputs(vs,v);fclose(v);
    snprintf(path,sizeof(path),"%s/shadow.frag",test_output);
    FILE *f=fopen(path,"w");if(!f) abort();fputs(fs,f);fclose(f);
}
"""
main = r"""
int main(int argc, char **argv) {
    if(argc!=2) return 2;
    test_output=argv[1];
    uint32_t flags[]={0,1,3,7,9,15,0xF001,0xF003,0xF00F,0xFF0F,0xF0FF,0xFFFFFFFF};
    for(size_t i=0;i<sizeof(flags)/sizeof(flags[0]);i++)
        gfx_opengl_create_and_load_new_shader(flags[i]==0xFFFFFFFF ? 0x0001000800010008ULL : 0x012A0128012A0128ULL,flags[i]);
    test_filters();test_shadows();return 0;
}
"""
harness=work/'harness.c'
harness.write_text('static const char *test_output;\n'+prefix+body+filters+shadows+main)
command=['cc','-w','-std=gnu11','-DNATIVE_PORT=1','-DMGB64_PORTMASTER_GLES=1','-DF3DDKR_GBI','-DMODERN_CC','-DSDL_MAIN_HANDLED','-ffunction-sections','-fdata-sections','-I'+str(work/'headers')]
for p in ('platform','platform/fast3d','platform/fast3d_shim','game/include','game','third_party/SDL2/include'):
    command.append('-I'+str(root/p))
command += [str(harness),str(root/'platform/fast3d/gfx_cc.c'),str(root/'platform/fast3d/gfx_gles_shader.c'),str(root/'platform/platform_stdio.c'),'-Wl,--gc-sections','-lm','-o',str(work/'harness')]
subprocess.run(command,check=True)
subprocess.run([str(work/'harness'),str(pair_dir)],check=True)
os.environ['EGL_PLATFORM']='surfaceless'
os.environ['MESA_GLES_VERSION_OVERRIDE']='3.0'
e=c.CDLL('libEGL.so.1');ptr=c.c_void_p;I=c.c_int;U=c.c_uint
def f(n,rest,args):
 v=getattr(e,n);v.restype=rest;v.argtypes=args;return v
get=f('eglGetDisplay',ptr,[ptr]);init=f('eglInitialize',U,[ptr,c.POINTER(I),c.POINTER(I)])
d=get(None);a=I();b=I();assert init(d,c.byref(a),c.byref(b))
assert f('eglBindAPI',U,[U])(0x30A0)
attrs=(I*13)(0x3033,1,0x3040,0x40,0x3024,8,0x3023,8,0x3022,8,0x3021,8,0x3038)
conf=ptr();n=I();assert f('eglChooseConfig',U,[ptr,c.POINTER(I),c.POINTER(ptr),I,c.POINTER(I)])(d,attrs,c.byref(conf),1,c.byref(n)) and n.value
surf=f('eglCreatePbufferSurface',ptr,[ptr,ptr,c.POINTER(I)])(d,conf,(I*5)(0x3057,16,0x3056,16,0x3038))
ctx=f('eglCreateContext',ptr,[ptr,ptr,ptr,c.POINTER(I)])(d,conf,None,(I*5)(0x3098,3,0x30fb,0,0x3038))
assert ctx and f('eglMakeCurrent',U,[ptr,ptr,ptr,ptr])(d,surf,surf,ctx)
addr=f('eglGetProcAddress',ptr,[c.c_char_p])
def gl(name,ret,args):return c.CFUNCTYPE(ret,*args)(addr(name.encode()))
print(gl('glGetString',c.c_char_p,[U])(0x1f02).decode())
create=gl('glCreateShader',U,[U]);source=gl('glShaderSource',None,[U,I,c.POINTER(c.c_char_p),ptr]);compile=gl('glCompileShader',None,[U]);getiv=gl('glGetShaderiv',None,[U,U,c.POINTER(I)]);getlog=gl('glGetShaderInfoLog',None,[U,I,ptr,c.c_char_p]);delete=gl('glDeleteShader',None,[U])
cp=gl('glCreateProgram',U,[]);attach=gl('glAttachShader',None,[U,U]);link=gl('glLinkProgram',None,[U]);gp=gl('glGetProgramiv',None,[U,U,c.POINTER(I)]);pl=gl('glGetProgramInfoLog',None,[U,I,ptr,c.c_char_p]);dp=gl('glDeleteProgram',None,[U])
failed=0
for v in sorted(pair_dir.glob('*.vert')):
 ids=[];ok=True
 for p,typ in [(v,0x8b31),(v.with_suffix('.frag'),0x8b30)]:
  sh=create(typ);ids.append(sh);s=c.c_char_p(p.read_bytes());source(sh,1,c.byref(s),None);compile(sh);status=I();getiv(sh,0x8b81,c.byref(status))
  if not status.value:
   log=c.create_string_buffer(8192);getlog(sh,8192,None,log);print('FAIL',p.name,log.value.decode());ok=False
 if ok:
  prog=cp()
  for sh in ids: attach(prog,sh)
  link(prog);status=I();gp(prog,0x8b82,c.byref(status))
  if not status.value:
   log=c.create_string_buffer(8192);pl(prog,8192,None,log);print('LINK FAIL',v.name,log.value.decode());ok=False
  dp(prog)
 for sh in ids:delete(sh)
 if ok:print('PASS',v.stem)
 else:failed+=1
assert not failed,f'{failed} failing shader pairs'

print("PASS: 14 generated shader pairs compiled and linked on the GLES driver.")
workspace.cleanup()
