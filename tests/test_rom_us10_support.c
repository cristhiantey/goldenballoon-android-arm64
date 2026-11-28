#include <assert.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>

#include "rom_validation.h"

#define ROM_SIZE 0x00C00000u
#define US10_LUT_START 0x0ECB60u
#define US10_LUT_END 0x0ECC30u
#define US10_ROM_END 0x00AC9630u
#define MOD_ROM_SIZE 0x00BD4A50u /* 12,405,328 bytes: fixture size reported by Android */

static void put_be32(uint8_t *p, uint32_t value) {
    p[0] = (uint8_t)(value >> 24);
    p[1] = (uint8_t)(value >> 16);
    p[2] = (uint8_t)(value >> 8);
    p[3] = (uint8_t)value;
}

int main(void) {
    uint8_t *rom = (uint8_t *)calloc(1, ROM_SIZE);
    DkrRomValidation result;
    DkrRomValidationOptions strict = {0, 0};
    DkrRomValidationOptions modified = {0, 1};
    uint32_t i;
    uint8_t *expanded;

    assert(rom != NULL);
    /* Header metadata identifies US 1.0; this synthetic image is intentionally
     * not a game ROM and must fail clean integrity validation below. */
    rom[0] = 0x80; rom[1] = 0x37; rom[2] = 0x12; rom[3] = 0x40;
    put_be32(rom + 0x10, 0x53D440E7u);
    put_be32(rom + 0x14, 0x7519B011u);
    memcpy(rom + 0x20, "Diddy Kong Racing   ", 20);
    rom[0x3B] = 'N'; rom[0x3C] = 'D'; rom[0x3D] = 'Y';
    rom[0x3E] = 'E'; rom[0x3F] = 0x00;
    put_be32(rom + US10_LUT_START, 50u);
    for (i = 0; i <= 50; i++) {
        uint32_t offset = i == 50u ? US10_ROM_END - US10_LUT_END : 0u;
        put_be32(rom + US10_LUT_START + 4u * (i + 1u), offset);
    }

    assert(!dkr_rom_validate_image(rom, ROM_SIZE, "synthetic US 1.0", &strict, &result));
    assert(result.id.verdict == DKR_ROM_SUPPORTED);
    assert(strcmp(result.id.decompBuild, "us.v77") == 0);
    assert(result.code == DKR_ROM_VALIDATION_HASH_MISMATCH);

    /* A modified image is accepted only with the explicit developer option,
     * and only after its revision-specific lookup table passes bounds checks. */
    assert(dkr_rom_validate_image(rom, ROM_SIZE, "synthetic US 1.0", &modified, &result));
    assert(result.code == DKR_ROM_VALIDATION_OK);
    assert(strcmp(result.id.decompBuild, "us.v77") == 0);
    assert(strcmp(dkr_rom_reference_sha1("us.v77"), "0cb115d8716dbbc2922fda38e533b9fe63bb9670") == 0);
    assert(result.id.validatedRomEnd == US10_ROM_END);

    /* Variable-size XDelta output is allowed only by the managed-mod policy.
     * This synthetic image models the byte count shown by the user's Android
     * error, and moves the last LUT terminator to the actual end of the image. */
    expanded = (uint8_t *)calloc(1, MOD_ROM_SIZE);
    assert(expanded != NULL);
    memcpy(expanded, rom, MOD_ROM_SIZE);
    put_be32(expanded + US10_LUT_START + 4u * 51u,
             MOD_ROM_SIZE - US10_LUT_END);
    assert(dkr_rom_validate_image(expanded, MOD_ROM_SIZE,
                                  "synthetic expanded DKR mod", &modified, &result));
    assert(result.id.verdict == DKR_ROM_SUPPORTED);
    assert(strcmp(result.id.decompBuild, "us.v77") == 0);
    assert(result.id.romEnd == US10_ROM_END);
    assert(result.id.validatedRomEnd == MOD_ROM_SIZE);

    /* The same variable-sized image is not accepted as a clean base. */
    assert(!dkr_rom_validate_image(expanded, MOD_ROM_SIZE,
                                   "synthetic expanded base", &strict, &result));
    assert(result.code == DKR_ROM_VALIDATION_WRONG_SIZE);

    /* A short image, a non-word-aligned image, and a cartridge larger than
     * 64 MiB remain rejected before any asset pointer can be dereferenced. */
    assert(!dkr_rom_validate_image(expanded, US10_ROM_END - 4u,
                                   "synthetic truncated mod", &modified, &result));
    assert(result.code == DKR_ROM_VALIDATION_WRONG_SIZE);
    assert(!dkr_rom_validate_image(expanded, MOD_ROM_SIZE - 2u,
                                   "synthetic misaligned mod", &modified, &result));
    assert(!dkr_rom_validate_image(expanded, DKR_ROM_MAX_SIZE_BYTES + 4u,
                                   "synthetic oversized mod", &modified, &result));

    free(expanded);
    free(rom);
    return 0;
}
