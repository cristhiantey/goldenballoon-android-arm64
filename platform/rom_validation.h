/**
 * rom_validation.h — authoritative, side-effect-free validation of a loaded
 * Diddy Kong Racing cartridge image.
 *
 * Every user-facing entry point must use this contract before calling the
 * engine.  The engine uses it again at its trust boundary.  That deliberate
 * second call is cheap compared with boot and prevents a file replaced between
 * selection and Play from bypassing validation.
 */
#ifndef MDKR_ROM_VALIDATION_H
#define MDKR_ROM_VALIDATION_H

#include <stddef.h>
#include <stdint.h>

#include "rom_id.h"
#include "sha256.h"
#include "sha1.h"

#ifdef __cplusplus
extern "C" {
#endif

/* Clean user-supplied base images remain exact 12 MiB reference dumps.
 * Managed XDelta outputs may be shorter (when the patch omits unused trailing
 * cartridge padding) or larger (when the patch expands assets), but are bounded
 * to the N64 64 MiB cartridge address space and validated against their DKR LUT. */
#define DKR_ROM_SIZE_BYTES      0x00C00000u
#define DKR_ROM_MAX_SIZE_BYTES  0x04000000u

typedef enum {
    DKR_ROM_VALIDATION_OK = 0,
    DKR_ROM_VALIDATION_WRONG_SIZE,
    DKR_ROM_VALIDATION_WRONG_BYTE_ORDER,
    DKR_ROM_VALIDATION_UNSUPPORTED_REVISION,
    DKR_ROM_VALIDATION_HASH_MISMATCH,
    DKR_ROM_VALIDATION_INVALID_LAYOUT,
    DKR_ROM_VALIDATION_BASE_MISMATCH
} DkrRomValidationCode;

typedef struct {
    int allowAnyRevision;
    int allowModified;
} DkrRomValidationOptions;

typedef struct {
    DkrRomValidationCode code;
    DkrRomId id;
    char byteOrder[4];
    char sha256[MDKR_SHA256_HEX_SIZE];
    char sha1[MDKR_SHA1_HEX_SIZE];
    /* Sized for the longest refusal sentence PLUS a deep worktree path: the
     * two-revision supported list pushed the OTHER_REVISION sentence past 512
     * with a long absolute path, and a truncated native verdict diverges from
     * the browser's uncapped one -- exactly what check_rom_revision flags. */
    char message[1024];
} DkrRomValidation;

/** Return the explicit developer overrides currently set in the environment. */
DkrRomValidationOptions dkr_rom_validation_options_from_env(void);

/** Reference SHA-256/SHA-1 for a supported decomp build, or NULL if unknown. */
const char *dkr_rom_reference_sha256(const char *build);
const char *dkr_rom_reference_sha1(const char *build);

/**
 * Validate `data` in the same order as the engine loads it. Clean input requires
 * the exact 12 MiB reference size and digest. `allowModified` permits a managed
 * DKR mod image in the 64 MiB cartridge range only when its revision header,
 * revision-specific asset LUT, and every LUT offset remain inside the image.
 * `DkrRomId.validatedRomEnd` records the final validated master-LUT terminator;
 * runtime DMA and optional gameplay-table readers must use it instead of the
 * vanilla linker end when a managed mod legitimately changes resource layout.
 *
 * .v64/.n64 input is normalized in place to canonical .z64 order.  Returns 1
 * only when the image is safe to boot under `options`.  `displayName` is used
 * only in the actionable result message and may be NULL.
 */
int dkr_rom_validate_image(uint8_t *data, uint32_t size,
                           const char *displayName,
                           const DkrRomValidationOptions *options,
                           DkrRomValidation *out);

/** Same validator, additionally requiring the revision declared by the
 * VCDIFF application header / chain manifest.  NULL preserves header-only
 * identification for normal ROM boot. */
int dkr_rom_validate_image_for_build(uint8_t *data, uint32_t size,
                                     const char *displayName,
                                     const DkrRomValidationOptions *options,
                                     const char *expectedBuild,
                                     DkrRomValidation *out);

/** Locate and validate the master asset LUT.  The retail offset for the
 * identified base is tried first; otherwise all 4-byte-aligned positions are
 * scanned.  Ambiguous matches are rejected. */
int dkr_rom_locate_lut(const uint8_t *data, uint32_t size, DkrRomId *id,
                       char *reason, size_t reasonSize);

#ifdef __cplusplus
}
#endif

#endif /* MDKR_ROM_VALIDATION_H */
