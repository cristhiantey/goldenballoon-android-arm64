#ifndef MDKR_GLES_SHADER_H
#define MDKR_GLES_SHADER_H
#include <stdbool.h>
#include <stddef.h>
/* Emulate affine varyings in GLES without an optional vendor extension. */
bool mdkr_gles_affine_shader(char *vs, size_t vcap, char *fs, size_t fcap);
#endif
