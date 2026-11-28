#include <assert.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "rom_validation.h"

static void put_be32(uint8_t *dst, uint32_t value) {
    dst[0] = (uint8_t) (value >> 24);
    dst[1] = (uint8_t) (value >> 16);
    dst[2] = (uint8_t) (value >> 8);
    dst[3] = (uint8_t) value;
}

static uint8_t *make_synthetic_header(uint32_t crc1, uint32_t crc2,
                                      uint8_t country, uint8_t revision) {
    uint8_t *image = (uint8_t *) calloc(1, DKR_ROM_SIZE_BYTES);
    assert(image != NULL);
    /* The body intentionally is not a ROM dump. These fixtures verify the
     * validator's rejection path after revision identification, not bootability. */
    image[0] = 0x80; image[1] = 0x37; image[2] = 0x12; image[3] = 0x40;
    put_be32(image + 0x10, crc1);
    put_be32(image + 0x14, crc2);
    memcpy(image + 0x20, "DIDDY KONG RACING", 17);
    image[0x3B] = 'N';
    image[0x3C] = 'D'; image[0x3D] = 'Y';
    image[0x3E] = country;
    image[0x3F] = revision;
    return image;
}

static void test_us10_header_alone_is_not_accepted(void) {
    uint8_t *image = make_synthetic_header(0x53D440E7u, 0x7519B011u, 'E', 0x00);
    DkrRomValidation result;
    assert(!dkr_rom_validate_image(image, DKR_ROM_SIZE_BYTES, "synthetic-us10",
                                   NULL, &result));
    assert(strcmp(result.id.decompBuild, "us.v77") == 0);
    assert(result.code == DKR_ROM_VALIDATION_HASH_MISMATCH);
    assert(strcmp(dkr_rom_reference_sha1("us.v77"),
                  "0cb115d8716dbbc2922fda38e533b9fe63bb9670") == 0);
    free(image);
}

static void test_us11_header_alone_is_not_accepted(void) {
    uint8_t *image = make_synthetic_header(0xE402430Du, 0xD2FCFC9Du, 'E', 0x01);
    DkrRomValidation result;
    assert(!dkr_rom_validate_image(image, DKR_ROM_SIZE_BYTES, "synthetic-us11",
                                   NULL, &result));
    assert(strcmp(result.id.decompBuild, "us.v80") == 0);
    assert(result.code == DKR_ROM_VALIDATION_HASH_MISMATCH);
    assert(strcmp(dkr_rom_reference_sha256("us.v80"),
                  "7de1a8fb2a9558cfc3d9ad4497df698c1e89cf7095ac1531557df2af40ba8bcf") == 0);
    free(image);
}

static void test_unknown_revision_is_refused(void) {
    uint8_t *image = make_synthetic_header(0x01020304u, 0x05060708u, 'E', 0x02);
    DkrRomValidation result;
    assert(!dkr_rom_validate_image(image, DKR_ROM_SIZE_BYTES, "synthetic-unknown",
                                   NULL, &result));
    assert(result.code == DKR_ROM_VALIDATION_UNSUPPORTED_REVISION);
    assert(result.id.verdict == DKR_ROM_UNKNOWN_REVISION);
    free(image);
}

int main(void) {
    test_us10_header_alone_is_not_accepted();
    test_us11_header_alone_is_not_accepted();
    test_unknown_revision_is_refused();
    puts("rom_validation_policy_test: PASS (3 synthetic rejection scenarios; no ROM included)");
    return 0;
}
