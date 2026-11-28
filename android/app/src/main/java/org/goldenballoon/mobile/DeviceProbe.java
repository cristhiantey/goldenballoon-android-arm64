package org.goldenballoon.mobile;
import android.app.*;
import android.content.*;
import android.os.*;
import android.opengl.*;
import java.nio.*;
/** Driver work lives in :probe. A driver fault does not execute in the launcher. */
public final class DeviceProbe extends Service {
 static final int RUN=1,STAGE=2,DONE=3,ERROR=4;
 private boolean running;
 private final Bundle glesData=new Bundle();
 private final Messenger endpoint=new Messenger(new Handler(Looper.getMainLooper(),m->{
  if(m.what==RUN&&!running){running=true;final Messenger reply=m.replyTo;final Bundle input=m.getData();new Thread(()->runProbe(reply,input),"GB-device-probe").start();}return true;
 }));
 @Override public IBinder onBind(Intent i){return endpoint.getBinder();}
 @Override public void onDestroy(){super.onDestroy();android.os.Process.killProcess(android.os.Process.myPid());}
 private void record(String text){android.util.Log.i("GoldenBalloon","[PROBE] "+text);try(java.io.FileOutputStream out=new java.io.FileOutputStream(new java.io.File(this.getFilesDir(),"probe-report.txt"),true)){out.write((System.currentTimeMillis()+" "+text+"\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));}catch(java.io.IOException ignored){}}
 private void send(Messenger target,int what,int p,String text,Bundle data){record(text);try{Message m=Message.obtain(null,what);m.arg1=p;if(data==null)data=new Bundle();data.putString("message",text);m.setData(data);target.send(m);}catch(RemoteException ignored){}}
 private void runProbe(Messenger reply,Bundle input){
  try {
   try(java.io.FileOutputStream out=new java.io.FileOutputStream(new java.io.File(this.getFilesDir(),"probe-report.txt"))){out.write(new byte[0]);}
   send(reply,STAGE,8,"Comprobando memoria y arquitectura…",null);
   Bundle result=new Bundle();ActivityManager am=(ActivityManager)getSystemService(ACTIVITY_SERVICE);ActivityManager.MemoryInfo mem=new ActivityManager.MemoryInfo();am.getMemoryInfo(mem);
   boolean ultra=mem.lowMemory||mem.availMem<192L*1024*1024;
   boolean low=am.isLowRamDevice()||mem.totalMem<3L*1024*1024*1024||!android.os.Process.is64Bit();
   result.putLong("ram",mem.totalMem);result.putLong("available",mem.availMem);result.putString("abi",android.os.Process.is64Bit()?"arm64-v8a":"armeabi-v7a");
   record("ABI="+result.getString("abi")+" CPU="+Build.HARDWARE+" RAM="+mem.totalMem+" disponible="+mem.availMem+" lowMemory="+mem.lowMemory);
   if(mem.availMem<96L*1024*1024)throw new Exception("Memoria disponible insuficiente. Cierra otras aplicaciones y vuelve a intentarlo.");
   if(input.getBoolean("graphics",true)){
    send(reply,STAGE,20,"Probando OpenGL ES, shaders y framebuffer…",null);
    String gpu=testGles();result.putString("gpu",gpu);record(gpu);result.putAll(glesData);
    long cpuKhz=DevicePolicy.cpuKhz();int cores=Runtime.getRuntime().availableProcessors();
    low=low||DevicePolicy.tier(mem.totalMem,mem.availMem,am.isLowRamDevice(),android.os.Process.is64Bit(),cores,cpuKhz,glesData.getDouble("gpuMs"),Build.HARDWARE,gpu)>0;
    result.putLong("cpuKhz",cpuKhz);result.putInt("cores",cores);
    record("CPU cores="+cores+" maxKHz="+cpuKhz+" GPU probe ms="+glesData.getDouble("gpuMs"));
    result.putString("renderer","OpenGL ES");
    record("Renderer de aplicación fijado en OpenGL ES; no se carga Vulkan.");
   }
   send(reply,STAGE,36,"Cargando bibliotecas en el proceso de diagnóstico…",null);
   // This is the isolated :probe process: use v80 only for validation/JNI. The
   // separate :game process selects exactly one engine from the verified ROM ID.
   System.loadLibrary("c++_shared");System.loadLibrary("SDL2");System.loadLibrary("main");
   send(reply,STAGE,42,"Validando la ROM…",null);
   String error=LauncherActivity.nativeValidate(input.getString("rom"));if(error!=null)throw new Exception(error);
   String romBuild=LauncherActivity.nativeRomBuild(input.getString("rom"));
   if(romBuild==null||romBuild.isEmpty())throw new Exception("La ROM superó la validación pero no se pudo identificar su revisión exacta.");
   result.putString("romBuild",romBuild);
   result.putString("romLabel",RomBuildInfo.romLabel(romBuild));
   record("ROM validada="+romBuild+" label="+RomBuildInfo.romLabel(romBuild));
   int requested=input.getInt("profile",0);
   int tier=(input.getBoolean("safe")||requested==2||ultra)?2:(requested==1?0:(low?1:0));
   result.putInt("tier",tier);result.putInt("fpsCeiling",DevicePolicy.ceiling(tier,mem.totalMem,result.getLong("cpuKhz"),result.getDouble("gpuMs")));
   send(reply,DONE,48,"Comprobación OpenGL ES completada · "+(tier==2?"Super Lite":tier==1?"perfil automático ligero":"perfil estándar"),result);
  }catch(Throwable e){android.util.Log.e("GoldenBalloon","Preflight failure",e);send(reply,ERROR,0,e.getMessage()==null?e.toString():e.getMessage(),null);}
 }
 private String testGles() throws Exception {
  EGLDisplay display=EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);int[] version=new int[2];
  if(display==EGL14.EGL_NO_DISPLAY||!EGL14.eglInitialize(display,version,0,version,1))throw new Exception("EGL no pudo inicializarse: "+Integer.toHexString(EGL14.eglGetError()));
  String last="Sin configuración EGL ES3";
  try {
   for(int minor=0;minor<=2;minor++)for(int depth:new int[]{16,24}){
    EGLConfig[] config=new EGLConfig[1];int[] count=new int[1];
    int[] attrs={EGL14.EGL_RENDERABLE_TYPE,0x40,EGL14.EGL_SURFACE_TYPE,EGL14.EGL_PBUFFER_BIT,EGL14.EGL_RED_SIZE,8,EGL14.EGL_GREEN_SIZE,8,EGL14.EGL_BLUE_SIZE,8,EGL14.EGL_DEPTH_SIZE,depth,EGL14.EGL_NONE};
    if(!EGL14.eglChooseConfig(display,attrs,0,config,0,1,count,0)||count[0]<1)continue;
    EGLContext ctx=EGL14.eglCreateContext(display,config[0],EGL14.EGL_NO_CONTEXT,new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION,3,0x30FB,minor,EGL14.EGL_NONE},0);
    // EGL 1.4 drivers without KHR_create_context may only accept the major attribute.
    if(ctx==EGL14.EGL_NO_CONTEXT&&minor==0)ctx=EGL14.eglCreateContext(display,config[0],EGL14.EGL_NO_CONTEXT,new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION,3,EGL14.EGL_NONE},0);
    if(ctx==EGL14.EGL_NO_CONTEXT){last="Contexto ES3."+minor+": EGL "+Integer.toHexString(EGL14.eglGetError());continue;}
    EGLSurface surface=EGL14.EGL_NO_SURFACE;
    try {
     surface=EGL14.eglCreatePbufferSurface(display,config[0],new int[]{EGL14.EGL_WIDTH,256,EGL14.EGL_HEIGHT,256,EGL14.EGL_NONE},0);
     if(surface==EGL14.EGL_NO_SURFACE||!EGL14.eglMakeCurrent(display,surface,surface,ctx)){last="No se pudo activar la superficie EGL";continue;}
     int[] major=new int[1];GLES30.glGetIntegerv(GLES30.GL_MAJOR_VERSION,major,0);if(major[0]<3){last="El driver devolvió GLES inferior a 3.0";continue;}
     int[] tex=new int[1],fbo=new int[1],depthBuffer=new int[1];GLES30.glGenTextures(1,tex,0);GLES30.glGenFramebuffers(1,fbo,0);GLES30.glGenRenderbuffers(1,depthBuffer,0);
     try{GLES30.glBindTexture(GLES30.GL_TEXTURE_2D,tex[0]);GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D,0,GLES30.GL_RGBA8,256,256,0,GLES30.GL_RGBA,GLES30.GL_UNSIGNED_BYTE,null);GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D,GLES30.GL_TEXTURE_MIN_FILTER,GLES30.GL_NEAREST);GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D,GLES30.GL_TEXTURE_MAG_FILTER,GLES30.GL_NEAREST);GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER,fbo[0]);GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER,GLES30.GL_COLOR_ATTACHMENT0,GLES30.GL_TEXTURE_2D,tex[0],0);GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER,depthBuffer[0]);GLES30.glRenderbufferStorage(GLES30.GL_RENDERBUFFER,GLES30.GL_DEPTH_COMPONENT16,256,256);GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER,GLES30.GL_DEPTH_ATTACHMENT,GLES30.GL_RENDERBUFFER,depthBuffer[0]);if(GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)!=GLES30.GL_FRAMEBUFFER_COMPLETE)throw new Exception("Framebuffer ES3 incompleto");GLES30.glClearColor(1,0,0,1);GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT);glesData.putDouble("gpuMs",drawProbe());ByteBuffer pixel=ByteBuffer.allocateDirect(4);GLES30.glReadPixels(0,0,1,1,GLES30.GL_RGBA,GLES30.GL_UNSIGNED_BYTE,pixel);if(GLES30.glGetError()!=GLES30.GL_NO_ERROR||(pixel.get(1)&255)<240)throw new Exception("Falló la lectura del framebuffer ES3");}
     finally{GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER,0);GLES30.glDeleteRenderbuffers(1,depthBuffer,0);GLES30.glDeleteFramebuffers(1,fbo,0);GLES30.glDeleteTextures(1,tex,0);}
     int[] actualMinor=new int[1],maxTexture=new int[1];GLES30.glGetIntegerv(GLES30.GL_MINOR_VERSION,actualMinor,0);GLES30.glGetIntegerv(GLES30.GL_MAX_TEXTURE_SIZE,maxTexture,0);
     glesData.putInt("glesMinor",minor);glesData.putInt("glesDepth",depth);glesData.putInt("maxTexture",maxTexture[0]);record("EGL seleccionado: requested=3."+minor+" actual=3."+actualMinor[0]+" depth="+depth+" maxTexture="+maxTexture[0]);
     record("PASS: compilación/enlace GLSL ES300 y dibujo de triángulo en framebuffer RGBA8 con lectura real. GLSL: "+GLES30.glGetString(GLES30.GL_SHADING_LANGUAGE_VERSION));
     return GLES30.glGetString(GLES30.GL_VENDOR)+" · "+GLES30.glGetString(GLES30.GL_RENDERER)+" · "+GLES30.glGetString(GLES30.GL_VERSION);
    }catch(Exception ex){last=ex.getMessage();record("Fallo GLES3."+minor+" depth="+depth+": "+last);}
    finally{EGL14.eglMakeCurrent(display,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_CONTEXT);if(surface!=EGL14.EGL_NO_SURFACE)EGL14.eglDestroySurface(display,surface);EGL14.eglDestroyContext(display,ctx);}
   }
   throw new Exception(last);
  }finally{EGL14.eglTerminate(display);EGL14.eglReleaseThread();}
 }
 private static double drawProbe() throws Exception {
  int vs=0,fs=0,program=0;int[] vao=new int[1];
  try {
   vs=shader(GLES30.GL_VERTEX_SHADER,"#version 300 es\nvoid main(){vec2 p=vec2(float((gl_VertexID<<1)&2),float(gl_VertexID&2));gl_Position=vec4(p*2.0-1.0,0.0,1.0);}");
   fs=shader(GLES30.GL_FRAGMENT_SHADER,"#version 300 es\nprecision mediump float;out vec4 c;void main(){c=vec4(0,1,0,1);}");
   program=GLES30.glCreateProgram();GLES30.glAttachShader(program,vs);GLES30.glAttachShader(program,fs);GLES30.glLinkProgram(program);int[] ok=new int[1];GLES30.glGetProgramiv(program,GLES30.GL_LINK_STATUS,ok,0);
   if(ok[0]==0)throw new Exception("Enlace del render de prueba: "+GLES30.glGetProgramInfoLog(program));
   GLES30.glGenVertexArrays(1,vao,0);GLES30.glBindVertexArray(vao[0]);GLES30.glUseProgram(program);GLES30.glViewport(0,0,256,256);GLES30.glDrawArrays(GLES30.GL_TRIANGLES,0,3);GLES30.glFinish();long start=System.nanoTime();for(int i=0;i<64;i++)GLES30.glDrawArrays(GLES30.GL_TRIANGLES,0,3);GLES30.glFinish();return (System.nanoTime()-start)/64000000.0;
  } finally {GLES30.glUseProgram(0);GLES30.glBindVertexArray(0);if(vao[0]!=0)GLES30.glDeleteVertexArrays(1,vao,0);if(program!=0)GLES30.glDeleteProgram(program);if(vs!=0)GLES30.glDeleteShader(vs);if(fs!=0)GLES30.glDeleteShader(fs);}
 }
 private static int shader(int type,String source)throws Exception {int id=GLES30.glCreateShader(type);GLES30.glShaderSource(id,source);GLES30.glCompileShader(id);int[] ok=new int[1];GLES30.glGetShaderiv(id,GLES30.GL_COMPILE_STATUS,ok,0);if(ok[0]==0){String error=GLES30.glGetShaderInfoLog(id);GLES30.glDeleteShader(id);throw new Exception("Compilación GLSL: "+error);}return id;}
}
