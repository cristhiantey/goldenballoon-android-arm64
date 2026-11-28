#include "rom_id.h"

#include <stdio.h>
#include <string.h>

typedef struct Case {
    const char *name;
    const char *expectedBuild;
    char country;
    char cartA;
    char cartB;
    unsigned char version;
    int dkrTitle;
    unsigned int crc1;
    unsigned int crc2;
} Case;

static void put_be32(unsigned char *p, unsigned int value) {
    p[0] = (unsigned char)(value >> 24);
    p[1] = (unsigned char)(value >> 16);
    p[2] = (unsigned char)(value >> 8);
    p[3] = (unsigned char)value;
}

static void make_header(unsigned char hdr[0x40], const Case *test) {
    size_t i;
    memset(hdr, 0, 0x40);
    hdr[0x3B] = 'N';
    hdr[0x3C] = (unsigned char)test->cartA;
    hdr[0x3D] = (unsigned char)test->cartB;
    hdr[0x3E] = (unsigned char)test->country;
    hdr[0x3F] = test->version;
    for (i = 0; i < 20u; i++) hdr[0x20u + i] = ' ';
    if (test->dkrTitle) {
        static const char title[] = "Diddy Kong Racing";
        memcpy(hdr + 0x20u, title, sizeof(title) - 1u);
    } else {
        static const char title[] = "Banjo Kazooie";
        memcpy(hdr + 0x20u, title, sizeof(title) - 1u);
    }
    put_be32(hdr + 0x10u, test->crc1);
    put_be32(hdr + 0x14u, test->crc2);
}

int main(void) {
    static const Case cases[] = {
        {"edited_us10", "us.v77", 'E', 'N', 'E', 0x10u, 1, 0u, 0u},
        {"wrong_title", "us.v77", 'E', 'N', 'E', 0x10u, 0, 0u, 0u},
        {"pal_mismatch", "us.v77", 'P', 'P', 'L', 0x10u, 1, 0u, 0u},
        {"jpn_mismatch", "us.v77", 'J', 'D', 'Y', 0x10u, 1, 0u, 0u},
        {"crc_priority", "us.v77", 'E', 'N', 'E', 0x10u, 0, 0xE402430Du, 0xD2FCFC9Du},
        {"edited_us11", "us.v80", 'E', 'N', 'E', 0x11u, 1, 0u, 0u},
        {"pal11_no_hint", NULL, 'P', 'P', 'L', 0x11u, 1, 0u, 0u},
        {"jpn_no_hint", NULL, 'J', 'D', 'Y', 0x10u, 1, 0u, 0u}
    };
    size_t i;
    for (i = 0; i < sizeof(cases) / sizeof(cases[0]); i++) {
        unsigned char hdr[0x40];
        DkrRomId id;
        const char *verdict;
        make_header(hdr, &cases[i]);
        dkr_rom_identify_for_build(hdr, cases[i].expectedBuild, &id);
        switch (id.verdict) {
            case DKR_ROM_SUPPORTED: verdict = "supported"; break;
            case DKR_ROM_OTHER_REVISION: verdict = "other-revision"; break;
            case DKR_ROM_UNKNOWN_REVISION: verdict = "unknown-revision"; break;
            default: verdict = "not-dkr"; break;
        }
        printf("%s\t%s\t%s\t%d\n", cases[i].name, verdict,
               id.decompBuild != NULL ? id.decompBuild : "-", id.matchedByCrc);
    }
    return 0;
}
