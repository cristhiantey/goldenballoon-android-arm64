/* JNI bridge for the pinned xdelta3 decoder. This writes only a managed ROM copy. */
#include <jni.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <errno.h>
#include <fcntl.h>
#include <unistd.h>
#include <sys/stat.h>
#include "xdelta3.h"
#include "rom_validation.h"

#define GB_LEGACY_MAX_PATCH (64u * 1024u * 1024u)
#define GB_LEGACY_MAX_OUTPUT DKR_ROM_MAX_SIZE_BYTES

static jstring gb_delta_error(JNIEnv *env, const char *message) {
    return (*env)->NewStringUTF(env, message ? message : "Error XDelta desconocido.");
}
static int gb_read_limited(const char *path, uint8_t **out, size_t *out_size, size_t max_size) {
    FILE *f = fopen(path, "rb");
    long length;
    uint8_t *data;
    if (!f) return -1;
    if (fseek(f, 0, SEEK_END) != 0 || (length = ftell(f)) < 0 || (uint64_t)length > max_size ||
        fseek(f, 0, SEEK_SET) != 0) { fclose(f); return -2; }
    data = (uint8_t *)malloc((size_t)length ? (size_t)length : 1u);
    if (!data) { fclose(f); return -3; }
    if ((size_t)length && fread(data, 1, (size_t)length, f) != (size_t)length) {
        free(data); fclose(f); return -4;
    }
    { int io_error = ferror(f); if (fclose(f) != 0) io_error = 1; if (io_error) { free(data); return -4; } }
    *out = data; *out_size = (size_t)length; return 0;
}
static int gb_write_atomic(const char *path, const uint8_t *bytes, size_t length) {
    size_t plen = strlen(path);
    char *temporary = (char *)malloc(plen + 6);
    int fd, okay = 1;
    size_t written = 0;
    if (!temporary) return 0;
    memcpy(temporary, path, plen); memcpy(temporary + plen, ".part", 6);
    fd = open(temporary, O_WRONLY | O_CREAT | O_TRUNC | O_CLOEXEC | O_NOFOLLOW, 0600);
    if (fd < 0) { free(temporary); return 0; }
    while (written < length) {
        ssize_t n = write(fd, bytes + written, length - written);
        if (n < 0 && errno == EINTR) continue;
        if (n <= 0) { okay = 0; break; }
        written += (size_t)n;
    }
    if (okay && fsync(fd) != 0) okay = 0;
    if (close(fd) != 0) okay = 0;
    if (okay && rename(temporary, path) != 0) okay = 0;
    if (!okay) unlink(temporary);
    free(temporary);
    return okay;
}

JNIEXPORT jstring JNICALL Java_org_goldenballoon_mobile_LegacyDelta_nativeApplyXdelta(
    JNIEnv *env, jclass cls, jstring source_path, jstring patch_path, jstring output_path,
    jboolean allow_modified_source, jstring expected_build_arg) {
    const char *source_name = NULL, *patch_name = NULL, *output_name = NULL, *expected_build = NULL;
    uint8_t *source = NULL, *patch = NULL, *output = NULL;
    size_t source_size = 0, patch_size = 0, output_capacity = DKR_ROM_SIZE_BYTES;
    usize_t written = 0;
    DkrRomValidation source_info, output_info;
    DkrRomValidationOptions strict = {0, 0}, modified = {0, 1};
    int result;
    jstring error = NULL;
    (void)cls;
    if (!source_path || !patch_path || !output_path || !expected_build_arg)
        return gb_delta_error(env, "Rutas o revisión base XDelta incompletas.");
    source_name = (*env)->GetStringUTFChars(env, source_path, NULL);
    patch_name = (*env)->GetStringUTFChars(env, patch_path, NULL);
    output_name = (*env)->GetStringUTFChars(env, output_path, NULL);
    expected_build = (*env)->GetStringUTFChars(env, expected_build_arg, NULL);
    if (!source_name || !patch_name || !output_name || !expected_build) {
        error = gb_delta_error(env, "Memoria insuficiente al leer las rutas."); goto done;
    }
    if (strcmp(expected_build, "us.v77") != 0 && strcmp(expected_build, "us.v80") != 0) {
        error = gb_delta_error(env, "Revisión base del mod no admitida. Solo están habilitadas las bases US 1.0 y US 1.1."); goto done;
    }
    result = gb_read_limited(source_name, &source, &source_size,
        allow_modified_source ? DKR_ROM_MAX_SIZE_BYTES : DKR_ROM_SIZE_BYTES);
    if (result != 0 || source_size == 0 ||
        (!allow_modified_source && source_size != DKR_ROM_SIZE_BYTES)) {
        error = gb_delta_error(env, allow_modified_source
            ? "La ROM intermedia de la cadena supera 64 MiB o no se pudo leer."
            : "La ROM base limpia debe ser una imagen sin comprimir de exactamente 12 MiB.");
        goto done;
    }
    {
        int clean_source = dkr_rom_validate_image_for_build(source, (uint32_t)source_size,
                                                              "ROM de entrada", &strict,
                                                              expected_build, &source_info);
        if (!clean_source && !allow_modified_source) {
            error = gb_delta_error(env, source_info.message[0] ? source_info.message :
                                   "La ROM base no superó la validación de tamaño, huella y tabla de recursos.");
            goto done;
        }
        if (!clean_source && allow_modified_source &&
            !dkr_rom_validate_image_for_build(source, (uint32_t)source_size,
                                              "ROM intermedia modificada", &modified,
                                              expected_build, &source_info)) {
            error = gb_delta_error(env, source_info.message[0] ? source_info.message :
                                   "La ROM intermedia de la cadena no conserva una tabla de recursos DKR válida.");
            goto done;
        }
        if (source_info.id.decompBuild == NULL ||
            strcmp(source_info.id.decompBuild, expected_build) != 0) {
            char detail[384];
            snprintf(detail, sizeof(detail),
                     "Revisión de ROM incorrecta (%s). Este mod exige exactamente %s; "
                     "los parches US 1.0 y US 1.1 no son intercambiables.",
                     source_info.id.revisionName ? source_info.id.revisionName : "desconocida",
                     strcmp(expected_build, "us.v77") == 0 ? "Diddy Kong Racing US 1.0 (us.v77)" :
                                                              "Diddy Kong Racing US 1.1 (us.v80)");
            error = gb_delta_error(env, detail); goto done;
        }
        /* The strict validator checks the full reference SHA-1 for US 1.0 and
         * SHA-256 for US 1.1. Only later chain steps can pass the explicit
         * allow_modified_source flag, and those still must retain the same build. */
    }
    result = gb_read_limited(patch_name, &patch, &patch_size, GB_LEGACY_MAX_PATCH);
    if (result != 0 || patch_size < 4 || patch[0] != 0xd6 || patch[1] != 0xc3 || patch[2] != 0xc4 || patch[3] != 0) {
        error = gb_delta_error(env, "El archivo no es un parche XDelta/VCDIFF válido o supera 64 MiB."); goto done;
    }
    /* Start with the common clean-ROM capacity and grow only when the VCDIFF
     * stream proves that the result is larger. This avoids reserving 64 MiB for
     * every patch while still supporting expanded N64 cartridges safely. */
    for (;;) {
        uint8_t *grown = (uint8_t *)realloc(output, output_capacity);
        if (!grown) {
            error = gb_delta_error(env, "No hay memoria nativa suficiente para ampliar la salida XDelta. El máximo es 64 MiB; libera memoria y vuelve a intentar.");
            goto done;
        }
        output = grown;
        written = 0;
        result = xd3_decode_memory(patch, (usize_t)patch_size, source,
            (usize_t)source_size, output, &written,
            (usize_t)output_capacity, 0);
        if (result != ENOSPC || output_capacity >= GB_LEGACY_MAX_OUTPUT)
            break;
        if (output_capacity > GB_LEGACY_MAX_OUTPUT / 2u)
            output_capacity = GB_LEGACY_MAX_OUTPUT;
        else
            output_capacity *= 2u;
    }
    if (result != 0) {
        const char *code_name = "XD3_ERROR_DESCONOCIDO";
        /* Use stable symbolic names for the frequently encountered decoder outcomes. */
        switch (result) {
            case XD3_INVALID_INPUT: code_name = "XD3_INVALID_INPUT"; break;
            case ENOSPC: code_name = "ENOSPC"; break;
            case XD3_INTERNAL: code_name = "XD3_INTERNAL"; break;
            case XD3_TOOFARBACK: code_name = "XD3_TOOFARBACK"; break;
            default: break;
        }
        char detail[512];
        const char *cause = result == ENOSPC ? "la salida superó el máximo seguro de 64 MiB para una ROM N64" :
            (result == XD3_UNIMPLEMENTED ? "el parche utiliza una compresión secundaria no disponible" :
             (result == XD3_INVALID_INPUT ? "parche truncado, corrupto, incorrecto o aplicado fuera de orden" : "error interno del decoder o formato no compatible"));
        snprintf(detail, sizeof(detail), "XDelta no pudo decodificar: %s (código %d; salida parcial %llu bytes; máximo 64 MiB). Causa probable: %s. Comprueba que el parche corresponda a la ROM base %s o aplica los pasos de la cadena en orden. ROM original intacta.", code_name, result, (unsigned long long)written, cause, strcmp(expected_build, "us.v77") == 0 ? "US 1.0" : "US 1.1");
        error = gb_delta_error(env, detail); goto done;
    }
    if (written == 0 || written > GB_LEGACY_MAX_OUTPUT ||
        (written & 3u) != 0u) {
        char detail[384];
        snprintf(detail, sizeof(detail),
                 "XDelta produjo un tamaño de salida no admisible (%llu bytes). "
                 "El límite del cartucho N64 es 64 MiB y la imagen debe estar "
                 "alineada a 4 bytes. No se activó; la ROM original permanece intacta.",
                 (unsigned long long)written);
        error = gb_delta_error(env, detail); goto done;
    }
    if (!dkr_rom_validate_image_for_build(output, (uint32_t)written,
                                          "ROM modificada", &modified,
                                          expected_build, &output_info)) {
        char detail[512];
        snprintf(detail, sizeof(detail),
                 "El parche se pudo decodificar, pero su salida no pasa la validación de Diddy Kong Racing: %s. Puede ser un mod de otro juego, una ROM base equivocada o una modificación que altera estructuras que este motor no admite. No se activó; la ROM original permanece intacta.",
                 output_info.message[0] ? output_info.message : "tabla de recursos o estructura inválida");
        error = gb_delta_error(env, detail); goto done;
    }
    if (output_info.id.decompBuild == NULL || strcmp(output_info.id.decompBuild, expected_build) != 0) {
        char detail[384];
        snprintf(detail, sizeof(detail),
                 "La salida es una imagen DKR, pero su revisión (%s) no coincide con la base declarada (%s). No se activó y la ROM original permanece intacta.",
                 output_info.id.revisionName ? output_info.id.revisionName : "desconocida",
                 strcmp(expected_build, "us.v77") == 0 ? "US 1.0 (us.v77)" : "US 1.1 (us.v80)");
        error = gb_delta_error(env, detail); goto done;
    }
    if (!gb_write_atomic(output_name, output, (size_t)written)) {
        error = gb_delta_error(env, "No se pudo guardar de forma atómica la ROM de trabajo."); goto done;
    }
    error = NULL;
done:
    if (source) { memset(source, 0, source_size); free(source); }
    if (patch) { memset(patch, 0, patch_size); free(patch); }
    if (output) {
        /* Zero only bytes written: output is capped at the 64 MiB N64 address
         * space, and the decoder runs beside the native renderer. */
        size_t wipe = written <= output_capacity ? (size_t)written : output_capacity;
        if (wipe) memset(output, 0, wipe);
        free(output);
    }
    if (source_name) (*env)->ReleaseStringUTFChars(env, source_path, source_name);
    if (patch_name) (*env)->ReleaseStringUTFChars(env, patch_path, patch_name);
    if (output_name) (*env)->ReleaseStringUTFChars(env, output_path, output_name);
    if (expected_build) (*env)->ReleaseStringUTFChars(env, expected_build_arg, expected_build);
    return error;
}

JNIEXPORT void JNICALL Java_org_goldenballoon_mobile_GameActivity_nativeSetModifiedRomAllowed(
    JNIEnv *env, jclass cls, jboolean allowed) {
    (void)env; (void)cls;
    /* Enabled only when GameActivity selects a verified managed output ROM. */
    if (allowed) setenv("MDKR_ROM_ALLOW_MODIFIED", "1", 1);
    else unsetenv("MDKR_ROM_ALLOW_MODIFIED");
}
