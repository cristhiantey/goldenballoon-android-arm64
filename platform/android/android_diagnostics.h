#ifndef GB_ANDROID_DIAGNOSTICS_H
#define GB_ANDROID_DIAGNOSTICS_H
#ifdef __ANDROID__
#include <android/log.h>
#include <stdio.h>
#include <stdarg.h>
void gb_android_stage(const char *message);
static inline void gb_android_log(const char *format, ...) {
    char message[2048]; va_list args;
    va_start(args, format); vsnprintf(message, sizeof(message), format, args); va_end(args);
    fprintf(stderr, "[ANDROID] %s\n", message); fflush(stderr);
    __android_log_write(ANDROID_LOG_INFO, "GoldenBalloon", message);
    gb_android_stage(message);
}
#else
#define gb_android_log(...) ((void)0)
#endif
#endif
