#include "rom_validation.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#define TEST_ROM_SIZE 0x00B5A740u
#define DYNAMIC_LUT_START 0x000E1240u
#define RETAIL_LUT_START 0x000ECB60u
#define LUT_BYTES 0xD0u
#define SECTION_COUNT 50u

static void put_be32(uint8_t *p, uint32_t value) {
    p[0] = (uint8_t)(value >> 24);
    p[1] = (uint8_t)(value >> 16);
    p[2] = (uint8_t)(value >> 8);
    p[3] = (uint8_t)value;
}

static void set_header(uint8_t *rom, char country, char cartA, char cartB,
                       uint8_t version, int dkrTitle) {
    size_t i;
    /* Individual byte assignments deliberately avoid a u32 N64-magic constant. */
    rom[0] = 0x80u;
    rom[1] = 0x37u;
    rom[2] = 0x12u;
    rom[3] = 0x40u;
    rom[0x3B] = (uint8_t)'N';
    rom[0x3C] = (uint8_t)cartA;
    rom[0x3D] = (uint8_t)cartB;
    rom[0x3E] = (uint8_t)country;
    rom[0x3F] = version;
    for (i = 0; i < 20u; i++) rom[0x20u + i] = (uint8_t)' ';
    if (dkrTitle) {
        static const char title[] = "Diddy Kong Racing";
        memcpy(rom + 0x20u, title, sizeof(title) - 1u);
    } else {
        static const char title[] = "Banjo Kazooie";
        memcpy(rom + 0x20u, title, sizeof(title) - 1u);
    }
}

static void write_lut(uint8_t *rom, uint32_t start, uint32_t lastOffset,
                      int corruptMonotonicity, uint32_t count) {
    uint32_t offsets[SECTION_COUNT + 1u];
    uint32_t i;
    put_be32(rom + start, count);
    for (i = 0; i <= SECTION_COUNT; i++) {
        offsets[i] = (uint32_t)((((uint64_t)lastOffset * i) / SECTION_COUNT) & ~3ull);
    }
    offsets[SECTION_COUNT] = lastOffset;
    if (corruptMonotonicity) offsets[10] = offsets[9] - 1u;
    for (i = 0; i <= SECTION_COUNT; i++) put_be32(rom + start + 4u + i * 4u, offsets[i]);

    /* Synthetic text-index table with two valid offsets and the required sentinel. */
    {
        uint32_t base = start + LUT_BYTES;
        uint32_t textTable = offsets[7];
        put_be32(rom + base + textTable, 0u);
        put_be32(rom + base + textTable + 4u, 16u);
        put_be32(rom + base + textTable + 8u, UINT32_MAX);
    }
    /* Model-offset table: two usable starts and a -1 terminator. */
    {
        uint32_t base = start + LUT_BYTES;
        uint32_t modelTable = offsets[28];
        put_be32(rom + base + modelTable, 0u);
        put_be32(rom + base + modelTable + 4u, 64u);
        put_be32(rom + base + modelTable + 8u, UINT32_MAX);
    }
    /* Audio table uses all thirteen indices consumed by audio.c. */
    {
        uint32_t base = start + LUT_BYTES;
        uint32_t audioTable = offsets[38];
        for (i = 0; i < 13u; i++) put_be32(rom + base + audioTable + i * 4u, (i + 1u) * 16u);
    }
}

static int validate_image(uint8_t *rom, const char *expectedBuild,
                          DkrRomValidation *result) {
    const DkrRomValidationOptions modified = {0, 1};
    return dkr_rom_validate_image_for_build(rom, TEST_ROM_SIZE, "fixture DKR mod",
                                            &modified, expectedBuild, result);
}

int main(int argc, char **argv) {
    uint8_t *rom;
    DkrRomId id;
    DkrRomValidation result;
    char reason[256];
    const char *mode = argc > 1 ? argv[1] : "valid";
    uint32_t lutStart = DYNAMIC_LUT_START;
    uint32_t lastOffset;
    int accepted;

    rom = (uint8_t *)calloc(TEST_ROM_SIZE, 1u);
    if (rom == NULL) return 90;
    set_header(rom, 'E', 'E', 'D', 0x10u, 1);
    lastOffset = TEST_ROM_SIZE - (lutStart + LUT_BYTES);
    write_lut(rom, lutStart, lastOffset,
              strcmp(mode, "nonmonotonic") == 0,
              strcmp(mode, "badcount") == 0 ? 51u : SECTION_COUNT);

    if (strcmp(mode, "ambiguous") == 0) {
        uint32_t second = 0x000E5000u;
        write_lut(rom, second, TEST_ROM_SIZE - (second + LUT_BYTES), 0, SECTION_COUNT);
        dkr_rom_identify_for_build(rom, "us.v77", &id);
        accepted = dkr_rom_locate_lut(rom, TEST_ROM_SIZE, &id, reason, sizeof(reason));
        free(rom);
        if (accepted) return 1;
        puts(reason);
        return strstr(reason, "ambigua") != NULL ? 0 : 2;
    }
    if (strcmp(mode, "badcount") == 0 || strcmp(mode, "nonmonotonic") == 0) {
        dkr_rom_identify_for_build(rom, "us.v77", &id);
        accepted = dkr_rom_locate_lut(rom, TEST_ROM_SIZE, &id, reason, sizeof(reason));
        free(rom);
        if (accepted) return 1;
        puts(reason);
        return strstr(reason, "LUT truncada") != NULL ? 0 : 2;
    }
    if (strcmp(mode, "truncated") == 0) {
        memset(rom + lutStart, 0, LUT_BYTES);
        lutStart = TEST_ROM_SIZE - 0x80u;
        put_be32(rom + lutStart, SECTION_COUNT);
        dkr_rom_identify_for_build(rom, "us.v77", &id);
        accepted = dkr_rom_locate_lut(rom, TEST_ROM_SIZE, &id, reason, sizeof(reason));
        free(rom);
        if (accepted) return 1;
        puts(reason);
        return 0;
    }
    if (strcmp(mode, "wronggame") == 0) {
        set_header(rom, 'E', 'E', 'D', 0x10u, 0);
    } else if (strcmp(mode, "pal") == 0) {
        set_header(rom, 'P', 'P', 'L', 0x10u, 1);
    } else if (strcmp(mode, "jpn") == 0) {
        set_header(rom, 'J', 'D', 'Y', 0x10u, 1);
    } else if (strcmp(mode, "crcpriority") == 0) {
        /* Header suggests US 1.0; matching CRC metadata must still select US 1.1. */
        put_be32(rom + 0x10u, 0xE402430Du);
        put_be32(rom + 0x14u, 0xD2FCFC9Du);
    }

    accepted = validate_image(rom, "us.v77", &result);
    if (strcmp(mode, "valid") == 0) {
        free(rom);
        if (!accepted) {
            fprintf(stderr, "%s\n", result.message);
            return 1;
        }
        printf("OK build=%s lut=0x%X end=0x%X count=%u\n",
               result.id.decompBuild, result.id.assetLutStart,
               result.id.validatedRomEnd, result.id.assetLutCount);
        return result.id.assetLutStart == DYNAMIC_LUT_START &&
               result.id.validatedRomEnd == TEST_ROM_SIZE &&
               result.id.assetLutCount == SECTION_COUNT ? 0 : 3;
    }
    free(rom);
    if (accepted) return 1;
    puts(result.message);
    if (strcmp(mode, "wronggame") == 0)
        return strstr(result.message, "no se identifica como Diddy Kong Racing") != NULL ? 0 : 4;
    if (strcmp(mode, "pal") == 0 || strcmp(mode, "jpn") == 0)
        return result.code == DKR_ROM_VALIDATION_BASE_MISMATCH ? 0 : 5;
    if (strcmp(mode, "crcpriority") == 0)
        return result.code == DKR_ROM_VALIDATION_BASE_MISMATCH ? 0 : 6;
    return 7;
}
