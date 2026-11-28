#include "gles_dispatch.h"
#include <SDL.h>
#include "android_diagnostics.h"
PFNGLACTIVETEXTUREPROC gb_glActiveTexture;
PFNGLATTACHSHADERPROC gb_glAttachShader;
PFNGLBINDATTRIBLOCATIONPROC gb_glBindAttribLocation;
PFNGLBINDBUFFERPROC gb_glBindBuffer;
PFNGLBINDFRAMEBUFFERPROC gb_glBindFramebuffer;
PFNGLBINDRENDERBUFFERPROC gb_glBindRenderbuffer;
PFNGLBINDTEXTUREPROC gb_glBindTexture;
PFNGLBINDVERTEXARRAYPROC gb_glBindVertexArray;
PFNGLBLENDFUNCPROC gb_glBlendFunc;
PFNGLBLITFRAMEBUFFERPROC gb_glBlitFramebuffer;
PFNGLBUFFERDATAPROC gb_glBufferData;
PFNGLBUFFERSUBDATAPROC gb_glBufferSubData;
PFNGLCHECKFRAMEBUFFERSTATUSPROC gb_glCheckFramebufferStatus;
PFNGLCLEARPROC gb_glClear;
PFNGLCLEARCOLORPROC gb_glClearColor;
PFNGLCLIENTWAITSYNCPROC gb_glClientWaitSync;
PFNGLCOLORMASKPROC gb_glColorMask;
PFNGLCOMPILESHADERPROC gb_glCompileShader;
PFNGLCOPYTEXSUBIMAGE2DPROC gb_glCopyTexSubImage2D;
PFNGLCREATEPROGRAMPROC gb_glCreateProgram;
PFNGLCREATESHADERPROC gb_glCreateShader;
PFNGLCULLFACEPROC gb_glCullFace;
PFNGLDELETEBUFFERSPROC gb_glDeleteBuffers;
PFNGLDELETEFRAMEBUFFERSPROC gb_glDeleteFramebuffers;
PFNGLDELETEPROGRAMPROC gb_glDeleteProgram;
PFNGLDELETERENDERBUFFERSPROC gb_glDeleteRenderbuffers;
PFNGLDELETESHADERPROC gb_glDeleteShader;
PFNGLDELETESYNCPROC gb_glDeleteSync;
PFNGLDELETETEXTURESPROC gb_glDeleteTextures;
PFNGLDELETEVERTEXARRAYSPROC gb_glDeleteVertexArrays;
PFNGLDEPTHFUNCPROC gb_glDepthFunc;
PFNGLDEPTHMASKPROC gb_glDepthMask;
PFNGLDISABLEPROC gb_glDisable;
PFNGLDISABLEVERTEXATTRIBARRAYPROC gb_glDisableVertexAttribArray;
PFNGLDRAWARRAYSPROC gb_glDrawArrays;
PFNGLDRAWBUFFERSPROC gb_glDrawBuffers;
PFNGLENABLEPROC gb_glEnable;
PFNGLENABLEVERTEXATTRIBARRAYPROC gb_glEnableVertexAttribArray;
PFNGLFENCESYNCPROC gb_glFenceSync;
PFNGLFINISHPROC gb_glFinish;
PFNGLFLUSHPROC gb_glFlush;
PFNGLFRAMEBUFFERRENDERBUFFERPROC gb_glFramebufferRenderbuffer;
PFNGLFRAMEBUFFERTEXTURE2DPROC gb_glFramebufferTexture2D;
PFNGLFRAMEBUFFERTEXTURELAYERPROC gb_glFramebufferTextureLayer;
PFNGLGENBUFFERSPROC gb_glGenBuffers;
PFNGLGENFRAMEBUFFERSPROC gb_glGenFramebuffers;
PFNGLGENRENDERBUFFERSPROC gb_glGenRenderbuffers;
PFNGLGENTEXTURESPROC gb_glGenTextures;
PFNGLGENVERTEXARRAYSPROC gb_glGenVertexArrays;
PFNGLGETATTRIBLOCATIONPROC gb_glGetAttribLocation;
PFNGLGETBOOLEANVPROC gb_glGetBooleanv;
PFNGLGETERRORPROC gb_glGetError;
PFNGLGETFLOATVPROC gb_glGetFloatv;
PFNGLGETINTEGERVPROC gb_glGetIntegerv;
PFNGLGETPROGRAMINFOLOGPROC gb_glGetProgramInfoLog;
PFNGLGETPROGRAMIVPROC gb_glGetProgramiv;
PFNGLGETSHADERINFOLOGPROC gb_glGetShaderInfoLog;
PFNGLGETSHADERIVPROC gb_glGetShaderiv;
PFNGLGETSTRINGPROC gb_glGetString;
PFNGLGETUNIFORMLOCATIONPROC gb_glGetUniformLocation;
PFNGLISENABLEDPROC gb_glIsEnabled;
PFNGLLINKPROGRAMPROC gb_glLinkProgram;
PFNGLPIXELSTOREIPROC gb_glPixelStorei;
PFNGLPOLYGONOFFSETPROC gb_glPolygonOffset;
PFNGLREADBUFFERPROC gb_glReadBuffer;
PFNGLREADPIXELSPROC gb_glReadPixels;
PFNGLRENDERBUFFERSTORAGEMULTISAMPLEPROC gb_glRenderbufferStorageMultisample;
PFNGLSCISSORPROC gb_glScissor;
PFNGLSHADERSOURCEPROC gb_glShaderSource;
PFNGLSTENCILFUNCPROC gb_glStencilFunc;
PFNGLSTENCILMASKPROC gb_glStencilMask;
PFNGLSTENCILOPPROC gb_glStencilOp;
PFNGLTEXIMAGE2DPROC gb_glTexImage2D;
PFNGLTEXIMAGE3DPROC gb_glTexImage3D;
PFNGLTEXPARAMETERFPROC gb_glTexParameterf;
PFNGLTEXPARAMETERIPROC gb_glTexParameteri;
PFNGLUNIFORM1FPROC gb_glUniform1f;
PFNGLUNIFORM1IPROC gb_glUniform1i;
PFNGLUNIFORM2FPROC gb_glUniform2f;
PFNGLUNIFORM3FPROC gb_glUniform3f;
PFNGLUNIFORM4FPROC gb_glUniform4f;
PFNGLUNIFORMMATRIX4FVPROC gb_glUniformMatrix4fv;
PFNGLUSEPROGRAMPROC gb_glUseProgram;
PFNGLVERTEXATTRIBPOINTERPROC gb_glVertexAttribPointer;
PFNGLVIEWPORTPROC gb_glViewport;
int gb_gl_load(void) {
    gb_glActiveTexture = (PFNGLACTIVETEXTUREPROC)SDL_GL_GetProcAddress("glActiveTexture");
    if (!gb_glActiveTexture) { gb_android_log("Missing GLES entrypoint: glActiveTexture"); return 0; }
    gb_glAttachShader = (PFNGLATTACHSHADERPROC)SDL_GL_GetProcAddress("glAttachShader");
    if (!gb_glAttachShader) { gb_android_log("Missing GLES entrypoint: glAttachShader"); return 0; }
    gb_glBindAttribLocation = (PFNGLBINDATTRIBLOCATIONPROC)SDL_GL_GetProcAddress("glBindAttribLocation");
    if (!gb_glBindAttribLocation) { gb_android_log("Missing GLES entrypoint: glBindAttribLocation"); return 0; }
    gb_glBindBuffer = (PFNGLBINDBUFFERPROC)SDL_GL_GetProcAddress("glBindBuffer");
    if (!gb_glBindBuffer) { gb_android_log("Missing GLES entrypoint: glBindBuffer"); return 0; }
    gb_glBindFramebuffer = (PFNGLBINDFRAMEBUFFERPROC)SDL_GL_GetProcAddress("glBindFramebuffer");
    if (!gb_glBindFramebuffer) { gb_android_log("Missing GLES entrypoint: glBindFramebuffer"); return 0; }
    gb_glBindRenderbuffer = (PFNGLBINDRENDERBUFFERPROC)SDL_GL_GetProcAddress("glBindRenderbuffer");
    if (!gb_glBindRenderbuffer) { gb_android_log("Missing GLES entrypoint: glBindRenderbuffer"); return 0; }
    gb_glBindTexture = (PFNGLBINDTEXTUREPROC)SDL_GL_GetProcAddress("glBindTexture");
    if (!gb_glBindTexture) { gb_android_log("Missing GLES entrypoint: glBindTexture"); return 0; }
    gb_glBindVertexArray = (PFNGLBINDVERTEXARRAYPROC)SDL_GL_GetProcAddress("glBindVertexArray");
    if (!gb_glBindVertexArray) { gb_android_log("Missing GLES entrypoint: glBindVertexArray"); return 0; }
    gb_glBlendFunc = (PFNGLBLENDFUNCPROC)SDL_GL_GetProcAddress("glBlendFunc");
    if (!gb_glBlendFunc) { gb_android_log("Missing GLES entrypoint: glBlendFunc"); return 0; }
    gb_glBlitFramebuffer = (PFNGLBLITFRAMEBUFFERPROC)SDL_GL_GetProcAddress("glBlitFramebuffer");
    if (!gb_glBlitFramebuffer) { gb_android_log("Missing GLES entrypoint: glBlitFramebuffer"); return 0; }
    gb_glBufferData = (PFNGLBUFFERDATAPROC)SDL_GL_GetProcAddress("glBufferData");
    if (!gb_glBufferData) { gb_android_log("Missing GLES entrypoint: glBufferData"); return 0; }
    gb_glBufferSubData = (PFNGLBUFFERSUBDATAPROC)SDL_GL_GetProcAddress("glBufferSubData");
    if (!gb_glBufferSubData) { gb_android_log("Missing GLES entrypoint: glBufferSubData"); return 0; }
    gb_glCheckFramebufferStatus = (PFNGLCHECKFRAMEBUFFERSTATUSPROC)SDL_GL_GetProcAddress("glCheckFramebufferStatus");
    if (!gb_glCheckFramebufferStatus) { gb_android_log("Missing GLES entrypoint: glCheckFramebufferStatus"); return 0; }
    gb_glClear = (PFNGLCLEARPROC)SDL_GL_GetProcAddress("glClear");
    if (!gb_glClear) { gb_android_log("Missing GLES entrypoint: glClear"); return 0; }
    gb_glClearColor = (PFNGLCLEARCOLORPROC)SDL_GL_GetProcAddress("glClearColor");
    if (!gb_glClearColor) { gb_android_log("Missing GLES entrypoint: glClearColor"); return 0; }
    gb_glClientWaitSync = (PFNGLCLIENTWAITSYNCPROC)SDL_GL_GetProcAddress("glClientWaitSync");
    if (!gb_glClientWaitSync) { gb_android_log("Missing GLES entrypoint: glClientWaitSync"); return 0; }
    gb_glColorMask = (PFNGLCOLORMASKPROC)SDL_GL_GetProcAddress("glColorMask");
    if (!gb_glColorMask) { gb_android_log("Missing GLES entrypoint: glColorMask"); return 0; }
    gb_glCompileShader = (PFNGLCOMPILESHADERPROC)SDL_GL_GetProcAddress("glCompileShader");
    if (!gb_glCompileShader) { gb_android_log("Missing GLES entrypoint: glCompileShader"); return 0; }
    gb_glCopyTexSubImage2D = (PFNGLCOPYTEXSUBIMAGE2DPROC)SDL_GL_GetProcAddress("glCopyTexSubImage2D");
    if (!gb_glCopyTexSubImage2D) { gb_android_log("Missing GLES entrypoint: glCopyTexSubImage2D"); return 0; }
    gb_glCreateProgram = (PFNGLCREATEPROGRAMPROC)SDL_GL_GetProcAddress("glCreateProgram");
    if (!gb_glCreateProgram) { gb_android_log("Missing GLES entrypoint: glCreateProgram"); return 0; }
    gb_glCreateShader = (PFNGLCREATESHADERPROC)SDL_GL_GetProcAddress("glCreateShader");
    if (!gb_glCreateShader) { gb_android_log("Missing GLES entrypoint: glCreateShader"); return 0; }
    gb_glCullFace = (PFNGLCULLFACEPROC)SDL_GL_GetProcAddress("glCullFace");
    if (!gb_glCullFace) { gb_android_log("Missing GLES entrypoint: glCullFace"); return 0; }
    gb_glDeleteBuffers = (PFNGLDELETEBUFFERSPROC)SDL_GL_GetProcAddress("glDeleteBuffers");
    if (!gb_glDeleteBuffers) { gb_android_log("Missing GLES entrypoint: glDeleteBuffers"); return 0; }
    gb_glDeleteFramebuffers = (PFNGLDELETEFRAMEBUFFERSPROC)SDL_GL_GetProcAddress("glDeleteFramebuffers");
    if (!gb_glDeleteFramebuffers) { gb_android_log("Missing GLES entrypoint: glDeleteFramebuffers"); return 0; }
    gb_glDeleteProgram = (PFNGLDELETEPROGRAMPROC)SDL_GL_GetProcAddress("glDeleteProgram");
    if (!gb_glDeleteProgram) { gb_android_log("Missing GLES entrypoint: glDeleteProgram"); return 0; }
    gb_glDeleteRenderbuffers = (PFNGLDELETERENDERBUFFERSPROC)SDL_GL_GetProcAddress("glDeleteRenderbuffers");
    if (!gb_glDeleteRenderbuffers) { gb_android_log("Missing GLES entrypoint: glDeleteRenderbuffers"); return 0; }
    gb_glDeleteShader = (PFNGLDELETESHADERPROC)SDL_GL_GetProcAddress("glDeleteShader");
    if (!gb_glDeleteShader) { gb_android_log("Missing GLES entrypoint: glDeleteShader"); return 0; }
    gb_glDeleteSync = (PFNGLDELETESYNCPROC)SDL_GL_GetProcAddress("glDeleteSync");
    if (!gb_glDeleteSync) { gb_android_log("Missing GLES entrypoint: glDeleteSync"); return 0; }
    gb_glDeleteTextures = (PFNGLDELETETEXTURESPROC)SDL_GL_GetProcAddress("glDeleteTextures");
    if (!gb_glDeleteTextures) { gb_android_log("Missing GLES entrypoint: glDeleteTextures"); return 0; }
    gb_glDeleteVertexArrays = (PFNGLDELETEVERTEXARRAYSPROC)SDL_GL_GetProcAddress("glDeleteVertexArrays");
    if (!gb_glDeleteVertexArrays) { gb_android_log("Missing GLES entrypoint: glDeleteVertexArrays"); return 0; }
    gb_glDepthFunc = (PFNGLDEPTHFUNCPROC)SDL_GL_GetProcAddress("glDepthFunc");
    if (!gb_glDepthFunc) { gb_android_log("Missing GLES entrypoint: glDepthFunc"); return 0; }
    gb_glDepthMask = (PFNGLDEPTHMASKPROC)SDL_GL_GetProcAddress("glDepthMask");
    if (!gb_glDepthMask) { gb_android_log("Missing GLES entrypoint: glDepthMask"); return 0; }
    gb_glDisable = (PFNGLDISABLEPROC)SDL_GL_GetProcAddress("glDisable");
    if (!gb_glDisable) { gb_android_log("Missing GLES entrypoint: glDisable"); return 0; }
    gb_glDisableVertexAttribArray = (PFNGLDISABLEVERTEXATTRIBARRAYPROC)SDL_GL_GetProcAddress("glDisableVertexAttribArray");
    if (!gb_glDisableVertexAttribArray) { gb_android_log("Missing GLES entrypoint: glDisableVertexAttribArray"); return 0; }
    gb_glDrawArrays = (PFNGLDRAWARRAYSPROC)SDL_GL_GetProcAddress("glDrawArrays");
    if (!gb_glDrawArrays) { gb_android_log("Missing GLES entrypoint: glDrawArrays"); return 0; }
    gb_glDrawBuffers = (PFNGLDRAWBUFFERSPROC)SDL_GL_GetProcAddress("glDrawBuffers");
    if (!gb_glDrawBuffers) { gb_android_log("Missing GLES entrypoint: glDrawBuffers"); return 0; }
    gb_glEnable = (PFNGLENABLEPROC)SDL_GL_GetProcAddress("glEnable");
    if (!gb_glEnable) { gb_android_log("Missing GLES entrypoint: glEnable"); return 0; }
    gb_glEnableVertexAttribArray = (PFNGLENABLEVERTEXATTRIBARRAYPROC)SDL_GL_GetProcAddress("glEnableVertexAttribArray");
    if (!gb_glEnableVertexAttribArray) { gb_android_log("Missing GLES entrypoint: glEnableVertexAttribArray"); return 0; }
    gb_glFenceSync = (PFNGLFENCESYNCPROC)SDL_GL_GetProcAddress("glFenceSync");
    if (!gb_glFenceSync) { gb_android_log("Missing GLES entrypoint: glFenceSync"); return 0; }
    gb_glFinish = (PFNGLFINISHPROC)SDL_GL_GetProcAddress("glFinish");
    if (!gb_glFinish) { gb_android_log("Missing GLES entrypoint: glFinish"); return 0; }
    gb_glFlush = (PFNGLFLUSHPROC)SDL_GL_GetProcAddress("glFlush");
    if (!gb_glFlush) { gb_android_log("Missing GLES entrypoint: glFlush"); return 0; }
    gb_glFramebufferRenderbuffer = (PFNGLFRAMEBUFFERRENDERBUFFERPROC)SDL_GL_GetProcAddress("glFramebufferRenderbuffer");
    if (!gb_glFramebufferRenderbuffer) { gb_android_log("Missing GLES entrypoint: glFramebufferRenderbuffer"); return 0; }
    gb_glFramebufferTexture2D = (PFNGLFRAMEBUFFERTEXTURE2DPROC)SDL_GL_GetProcAddress("glFramebufferTexture2D");
    if (!gb_glFramebufferTexture2D) { gb_android_log("Missing GLES entrypoint: glFramebufferTexture2D"); return 0; }
    gb_glFramebufferTextureLayer = (PFNGLFRAMEBUFFERTEXTURELAYERPROC)SDL_GL_GetProcAddress("glFramebufferTextureLayer");
    if (!gb_glFramebufferTextureLayer) { gb_android_log("Missing GLES entrypoint: glFramebufferTextureLayer"); return 0; }
    gb_glGenBuffers = (PFNGLGENBUFFERSPROC)SDL_GL_GetProcAddress("glGenBuffers");
    if (!gb_glGenBuffers) { gb_android_log("Missing GLES entrypoint: glGenBuffers"); return 0; }
    gb_glGenFramebuffers = (PFNGLGENFRAMEBUFFERSPROC)SDL_GL_GetProcAddress("glGenFramebuffers");
    if (!gb_glGenFramebuffers) { gb_android_log("Missing GLES entrypoint: glGenFramebuffers"); return 0; }
    gb_glGenRenderbuffers = (PFNGLGENRENDERBUFFERSPROC)SDL_GL_GetProcAddress("glGenRenderbuffers");
    if (!gb_glGenRenderbuffers) { gb_android_log("Missing GLES entrypoint: glGenRenderbuffers"); return 0; }
    gb_glGenTextures = (PFNGLGENTEXTURESPROC)SDL_GL_GetProcAddress("glGenTextures");
    if (!gb_glGenTextures) { gb_android_log("Missing GLES entrypoint: glGenTextures"); return 0; }
    gb_glGenVertexArrays = (PFNGLGENVERTEXARRAYSPROC)SDL_GL_GetProcAddress("glGenVertexArrays");
    if (!gb_glGenVertexArrays) { gb_android_log("Missing GLES entrypoint: glGenVertexArrays"); return 0; }
    gb_glGetAttribLocation = (PFNGLGETATTRIBLOCATIONPROC)SDL_GL_GetProcAddress("glGetAttribLocation");
    if (!gb_glGetAttribLocation) { gb_android_log("Missing GLES entrypoint: glGetAttribLocation"); return 0; }
    gb_glGetBooleanv = (PFNGLGETBOOLEANVPROC)SDL_GL_GetProcAddress("glGetBooleanv");
    if (!gb_glGetBooleanv) { gb_android_log("Missing GLES entrypoint: glGetBooleanv"); return 0; }
    gb_glGetError = (PFNGLGETERRORPROC)SDL_GL_GetProcAddress("glGetError");
    if (!gb_glGetError) { gb_android_log("Missing GLES entrypoint: glGetError"); return 0; }
    gb_glGetFloatv = (PFNGLGETFLOATVPROC)SDL_GL_GetProcAddress("glGetFloatv");
    if (!gb_glGetFloatv) { gb_android_log("Missing GLES entrypoint: glGetFloatv"); return 0; }
    gb_glGetIntegerv = (PFNGLGETINTEGERVPROC)SDL_GL_GetProcAddress("glGetIntegerv");
    if (!gb_glGetIntegerv) { gb_android_log("Missing GLES entrypoint: glGetIntegerv"); return 0; }
    gb_glGetProgramInfoLog = (PFNGLGETPROGRAMINFOLOGPROC)SDL_GL_GetProcAddress("glGetProgramInfoLog");
    if (!gb_glGetProgramInfoLog) { gb_android_log("Missing GLES entrypoint: glGetProgramInfoLog"); return 0; }
    gb_glGetProgramiv = (PFNGLGETPROGRAMIVPROC)SDL_GL_GetProcAddress("glGetProgramiv");
    if (!gb_glGetProgramiv) { gb_android_log("Missing GLES entrypoint: glGetProgramiv"); return 0; }
    gb_glGetShaderInfoLog = (PFNGLGETSHADERINFOLOGPROC)SDL_GL_GetProcAddress("glGetShaderInfoLog");
    if (!gb_glGetShaderInfoLog) { gb_android_log("Missing GLES entrypoint: glGetShaderInfoLog"); return 0; }
    gb_glGetShaderiv = (PFNGLGETSHADERIVPROC)SDL_GL_GetProcAddress("glGetShaderiv");
    if (!gb_glGetShaderiv) { gb_android_log("Missing GLES entrypoint: glGetShaderiv"); return 0; }
    gb_glGetString = (PFNGLGETSTRINGPROC)SDL_GL_GetProcAddress("glGetString");
    if (!gb_glGetString) { gb_android_log("Missing GLES entrypoint: glGetString"); return 0; }
    gb_glGetUniformLocation = (PFNGLGETUNIFORMLOCATIONPROC)SDL_GL_GetProcAddress("glGetUniformLocation");
    if (!gb_glGetUniformLocation) { gb_android_log("Missing GLES entrypoint: glGetUniformLocation"); return 0; }
    gb_glIsEnabled = (PFNGLISENABLEDPROC)SDL_GL_GetProcAddress("glIsEnabled");
    if (!gb_glIsEnabled) { gb_android_log("Missing GLES entrypoint: glIsEnabled"); return 0; }
    gb_glLinkProgram = (PFNGLLINKPROGRAMPROC)SDL_GL_GetProcAddress("glLinkProgram");
    if (!gb_glLinkProgram) { gb_android_log("Missing GLES entrypoint: glLinkProgram"); return 0; }
    gb_glPixelStorei = (PFNGLPIXELSTOREIPROC)SDL_GL_GetProcAddress("glPixelStorei");
    if (!gb_glPixelStorei) { gb_android_log("Missing GLES entrypoint: glPixelStorei"); return 0; }
    gb_glPolygonOffset = (PFNGLPOLYGONOFFSETPROC)SDL_GL_GetProcAddress("glPolygonOffset");
    if (!gb_glPolygonOffset) { gb_android_log("Missing GLES entrypoint: glPolygonOffset"); return 0; }
    gb_glReadBuffer = (PFNGLREADBUFFERPROC)SDL_GL_GetProcAddress("glReadBuffer");
    if (!gb_glReadBuffer) { gb_android_log("Missing GLES entrypoint: glReadBuffer"); return 0; }
    gb_glReadPixels = (PFNGLREADPIXELSPROC)SDL_GL_GetProcAddress("glReadPixels");
    if (!gb_glReadPixels) { gb_android_log("Missing GLES entrypoint: glReadPixels"); return 0; }
    gb_glRenderbufferStorageMultisample = (PFNGLRENDERBUFFERSTORAGEMULTISAMPLEPROC)SDL_GL_GetProcAddress("glRenderbufferStorageMultisample");
    if (!gb_glRenderbufferStorageMultisample) { gb_android_log("Missing GLES entrypoint: glRenderbufferStorageMultisample"); return 0; }
    gb_glScissor = (PFNGLSCISSORPROC)SDL_GL_GetProcAddress("glScissor");
    if (!gb_glScissor) { gb_android_log("Missing GLES entrypoint: glScissor"); return 0; }
    gb_glShaderSource = (PFNGLSHADERSOURCEPROC)SDL_GL_GetProcAddress("glShaderSource");
    if (!gb_glShaderSource) { gb_android_log("Missing GLES entrypoint: glShaderSource"); return 0; }
    gb_glStencilFunc = (PFNGLSTENCILFUNCPROC)SDL_GL_GetProcAddress("glStencilFunc");
    if (!gb_glStencilFunc) { gb_android_log("Missing GLES entrypoint: glStencilFunc"); return 0; }
    gb_glStencilMask = (PFNGLSTENCILMASKPROC)SDL_GL_GetProcAddress("glStencilMask");
    if (!gb_glStencilMask) { gb_android_log("Missing GLES entrypoint: glStencilMask"); return 0; }
    gb_glStencilOp = (PFNGLSTENCILOPPROC)SDL_GL_GetProcAddress("glStencilOp");
    if (!gb_glStencilOp) { gb_android_log("Missing GLES entrypoint: glStencilOp"); return 0; }
    gb_glTexImage2D = (PFNGLTEXIMAGE2DPROC)SDL_GL_GetProcAddress("glTexImage2D");
    if (!gb_glTexImage2D) { gb_android_log("Missing GLES entrypoint: glTexImage2D"); return 0; }
    gb_glTexImage3D = (PFNGLTEXIMAGE3DPROC)SDL_GL_GetProcAddress("glTexImage3D");
    if (!gb_glTexImage3D) { gb_android_log("Missing GLES entrypoint: glTexImage3D"); return 0; }
    gb_glTexParameterf = (PFNGLTEXPARAMETERFPROC)SDL_GL_GetProcAddress("glTexParameterf");
    if (!gb_glTexParameterf) { gb_android_log("Missing GLES entrypoint: glTexParameterf"); return 0; }
    gb_glTexParameteri = (PFNGLTEXPARAMETERIPROC)SDL_GL_GetProcAddress("glTexParameteri");
    if (!gb_glTexParameteri) { gb_android_log("Missing GLES entrypoint: glTexParameteri"); return 0; }
    gb_glUniform1f = (PFNGLUNIFORM1FPROC)SDL_GL_GetProcAddress("glUniform1f");
    if (!gb_glUniform1f) { gb_android_log("Missing GLES entrypoint: glUniform1f"); return 0; }
    gb_glUniform1i = (PFNGLUNIFORM1IPROC)SDL_GL_GetProcAddress("glUniform1i");
    if (!gb_glUniform1i) { gb_android_log("Missing GLES entrypoint: glUniform1i"); return 0; }
    gb_glUniform2f = (PFNGLUNIFORM2FPROC)SDL_GL_GetProcAddress("glUniform2f");
    if (!gb_glUniform2f) { gb_android_log("Missing GLES entrypoint: glUniform2f"); return 0; }
    gb_glUniform3f = (PFNGLUNIFORM3FPROC)SDL_GL_GetProcAddress("glUniform3f");
    if (!gb_glUniform3f) { gb_android_log("Missing GLES entrypoint: glUniform3f"); return 0; }
    gb_glUniform4f = (PFNGLUNIFORM4FPROC)SDL_GL_GetProcAddress("glUniform4f");
    if (!gb_glUniform4f) { gb_android_log("Missing GLES entrypoint: glUniform4f"); return 0; }
    gb_glUniformMatrix4fv = (PFNGLUNIFORMMATRIX4FVPROC)SDL_GL_GetProcAddress("glUniformMatrix4fv");
    if (!gb_glUniformMatrix4fv) { gb_android_log("Missing GLES entrypoint: glUniformMatrix4fv"); return 0; }
    gb_glUseProgram = (PFNGLUSEPROGRAMPROC)SDL_GL_GetProcAddress("glUseProgram");
    if (!gb_glUseProgram) { gb_android_log("Missing GLES entrypoint: glUseProgram"); return 0; }
    gb_glVertexAttribPointer = (PFNGLVERTEXATTRIBPOINTERPROC)SDL_GL_GetProcAddress("glVertexAttribPointer");
    if (!gb_glVertexAttribPointer) { gb_android_log("Missing GLES entrypoint: glVertexAttribPointer"); return 0; }
    gb_glViewport = (PFNGLVIEWPORTPROC)SDL_GL_GetProcAddress("glViewport");
    if (!gb_glViewport) { gb_android_log("Missing GLES entrypoint: glViewport"); return 0; }
    return 1;
}
