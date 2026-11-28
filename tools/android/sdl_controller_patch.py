"""Golden Balloon Android controller rumble adapter, applied to pinned SDL 2.32.8.
Altered SDL code is marked and retains upstream's license. Idempotent preparation.
"""
def apply_controller_patch(sdl):
    path=sdl/'src/joystick/android/SDL_sysjoystick.c'
    text=path.read_text()
    if 'Golden Balloon controller-only rumble adapter' in text:return
    marker='static int ANDROID_JoystickRumble(SDL_Joystick *joystick, Uint16 low_frequency_rumble, Uint16 high_frequency_rumble)'
    helper='''/* Golden Balloon controller-only rumble adapter (Cristhiantey port).
 * Android InputDevice IDs come from SDL's own joystick mapping, never ordering.
 * Keep the SDL timer/stop semantics; Java checks physical controller capabilities.
 */
#include "SDL_system.h"
static int GB_AndroidControllerMotor(SDL_Joystick *joystick, int strength)
{
    JNIEnv *env = (JNIEnv *)SDL_AndroidGetJNIEnv();
    jobject activity;
    jclass cls;
    jmethodID method;
    jboolean result = JNI_FALSE;
    joystick_hwdata *hw = (joystick_hwdata *)joystick->hwdata;
    if (!env || !hw) return 0;
    activity = (jobject)SDL_AndroidGetActivity();
    if (!activity) return 0;
    cls = (*env)->GetObjectClass(env, activity);
    method = cls ? (*env)->GetMethodID(env, cls, "controllerRumble", "(II)Z") : NULL;
    if (method) result = (*env)->CallBooleanMethod(env, activity, method, hw->device_id, strength);
    if ((*env)->ExceptionCheck(env)) { (*env)->ExceptionClear(env); result = JNI_FALSE; }
    if (cls) (*env)->DeleteLocalRef(env, cls);
    (*env)->DeleteLocalRef(env, activity);
    return result == JNI_TRUE;
}

'''
    old=marker+'\n{\n    return SDL_Unsupported();\n}'
    new=helper+marker+'''\n{
    const int strength = low_frequency_rumble > high_frequency_rumble ? low_frequency_rumble : high_frequency_rumble;
    return GB_AndroidControllerMotor(joystick, strength) ? 0 : SDL_Unsupported();
}'''
    cap='static Uint32 ANDROID_JoystickGetCapabilities(SDL_Joystick *joystick)\n{\n    return 0;\n}'
    if old not in text or cap not in text:raise RuntimeError('Unexpected SDL joystick source; review rumble adapter.')
    text=text.replace(old,new).replace(cap,'static Uint32 ANDROID_JoystickGetCapabilities(SDL_Joystick *joystick)\n{\n    return GB_AndroidControllerMotor(joystick, -1) ? SDL_JOYCAP_RUMBLE : 0;\n}')
    path.write_text(text)
