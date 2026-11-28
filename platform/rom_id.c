/**
 * rom_id.c — WHICH Diddy Kong Racing ROM is this, and can this build run it?
 *
 * ===========================================================================
 *  Why this file exists
 * ===========================================================================
 *
 * The gate used to be "12 MB, N64 magic, and the internal title contains
 * 'diddy'". ALL FIVE released DKR revisions pass all three. So handing this build
 * the European or Japanese cart did not produce an error — it read the master
 * asset lookup table from the wrong ROM offset and carried on. Measured (with the
 * gate forced off, MDKR_ROM_ANY_REVISION=1, and the us.v80 offsets still in use):
 *
 *     us.v77   LUT entry count reads 3,886,268,156 -> derived ASSET_AUDIO_TABLE
 *              size -453,982,075 -> SIGSEGV in sw32_arr (asset_swap_lut)
 *     pal.v77  entry count 830,361,298 -> size -1,327,275,831 -> same SIGSEGV
 *     pal.v80  entry count 0, so asset_table_load()'s `LUT[0] < assetIndex` guard
 *              returns NULL -> SIGSEGV in audio_init on addrPtr[ASSET_AUDIO_2]
 *     jpn.v79  entry count 0 -> the same NULL path
 *
 * This measurement applies only when the revision gate is deliberately bypassed
 * while the US 1.1 LUT offsets remain hard-coded. It explains why offsets must
 * be revision-specific; it is not a claim that each revision remains unsafe after
 * its offsets and data-boundary checks are applied. Full taxonomy: docs/ROM_REVISIONS.md.
 *
 * The offsets are per-revision because on the N64 they are LINKER-generated, and
 * there is no linker here. From the decompilation's own per-version splat configs
 * (ver/splat/dkr.*.yaml):
 *
 *     build     assets.lut   assets base   ROM end
 *     us.v77     0x0ECB60     0x0ECC30     0xAC9630
 *     pal.v77    0x0ECBF0     0x0ECCC0     0xAC96C0
 *     jpn.v79    0x0EE5D0     0x0EE6A0     0xB8E4E0
 *     us.v80     0x0ED0E0     0x0ED1B0     0xB8CFD0
 *     pal.v80    0x0ED170     0x0ED240     0xB8D060
 *
 * ===========================================================================
 *  Supported revisions and remaining limits
 * ===========================================================================
 *
 * This port runs its own compiled C (VERSION_us_v80 / REGION_NA) and reads ROM
 * assets through the per-revision linker-generated lookup table. Correct LUT
 * offsets are necessary but not sufficient: shorter or region-specific sections
 * still need explicit bounds and semantic checks.
 *
 *   us.v77 -> SUPPORTED FOR THE AUDITED PATH. It uses its own LUT offsets and an
 *              exact full-image SHA-1 reference. Its GAME_TEXT section is shorter
 *              than v80's; the native accessor re-checks the resolved index after
 *              the language offset and falls back to English when a translation
 *              entry is missing. This enables a US 1.0 base for compatible Legacy
 *              XDelta chains, but does not guarantee every patch is compatible.
 *
 *   us.v80 -> SUPPORTED with an exact full-image SHA-256 reference.
 *   pal.v80 -> SUPPORTED with an exact full-image SHA-256 reference and its own
 *              LUT offsets. The build uses REGION_NA; acceptance of the ROM image
 *              does not mean region-specific game semantics are all validated.
 *
 *   pal.v77 and jpn.v79 -> REFUSED. Their regional payload and language/save
 *              behavior require separate validation; Japan in particular needs
 *              REGION_JP font and EEPROM semantics, while this build uses REGION_NA.
 *
 * US 1.0's payload differs from v80 (26 of 50 sections match). In addition to the
 * audited GAME_TEXT guard, every asset sub-entry access must remain bounded. The
 * source guardrails and synthetic fixtures prove the validation paths; this bundle
 * does not contain a legally supplied clean ROM for end-to-end runtime verification.
 * Pixel parity, all courses, audio, saves and arbitrary community patches therefore
 * remain unverified and must not be represented as fully tested. PAL 1.0 and Japan
 * remain refused until their language/save behavior is audited.
 *
 * ===========================================================================
 *  How a revision is identified
 * ===========================================================================
 *
 * The expected values for all five revisions come from the decompilation's own
 * `src/hasm/header.s`, which emits them per `VERSION_*`. Verified against all five
 * real ROMs; each one's sha1 also matches the decomp's
 * ver/verification/dkr.<build>.sha1, so these are the reference dumps.
 *
 *     0x10  CRC1                }  the strongest signal: covers the ROM body,
 *     0x14  CRC2                }  so it survives a renamed or re-headered file
 *     0x20  internal title (20 bytes, "Diddy Kong Racing   " on every revision)
 *     0x3B  media format ('N' = cartridge)
 *     0x3C  cartridge id ("DY" for DKR)
 *     0x3E  country code ('E' = NTSC-U, 'P' = PAL, 'J' = NTSC-J)
 *     0x3F  version = revision | (savetype << 4)
 *
 * Order of preference: CRC pair first, header fields second. A matching CRC pair
 * is decisive — the ROM body is that revision whatever the header claims. Only
 * when no CRC pair matches do the header fields decide.
 *
 * Modified-header fallback is deliberately narrow: the N64 media byte and exact
 * Diddy Kong Racing title must match; for US/PAL countries E/P the cart-ID bytes
 * and high version nibble may differ, but the low revision nibble must agree with
 * the explicit expectedBuild (when supplied) or a known E/P revision row. This
 * admits mod headers such as NEDE/0x10 without treating arbitrary N64 titles as
 * DKR. Japan remains subject to its DY cart ID and is still unsupported by this
 * native runtime.
 *
 * Identification is not admission. rom_validation.c applies strict full-image
 * digests and the exact 12 MiB rule to clean imported bases. Only the managed
 * XDelta path passes the separate `allowModified` policy; even then it pins the
 * expected base revision and requires a complete, dynamically located LUT plus
 * in-range audio, text and model tables.
 *
 * ===========================================================================
 *  Note for anyone editing the constants
 * ===========================================================================
 * Do not write the N64 header magic as a 32-bit constant. tools/check_no_rom.sh
 * greps shipped artifacts for the byte sequence 80 37 12 40 anywhere in the file;
 * a `u32` holding 0x40123780 lands in the data section as exactly those four bytes
 * on a little-endian host and would trip the release gate. Compare the magic byte
 * by byte, as below.
 */
#include <stdio.h>
#include <string.h>

#include "rom_id.h"

/* Header field offsets (N64 ROM header, big-endian). */
#define HDR_CRC1        0x10
#define HDR_CRC2        0x14
#define HDR_TITLE       0x20
#define HDR_TITLE_LEN   20
#define HDR_MEDIA       0x3B
#define HDR_CART_ID     0x3C
#define HDR_COUNTRY     0x3E
#define HDR_VERSION     0x3F

typedef struct {
    const char *name;    /* human-facing revision name                    */
    const char *build;   /* decomp build id, matches ver/splat/dkr.*.yaml */
    char country;        /* header 0x3E                                   */
    uint8_t revision;    /* header 0x3F low nibble                        */
    uint32_t crc1;       /* header 0x10                                   */
    uint32_t crc2;       /* header 0x14                                   */
    uint32_t lutStart;   /* ver/splat: `assets.lut` segment start         */
    uint32_t lutEnd;     /* ver/splat: `assets` segment start             */
    uint32_t romEnd;     /* ver/splat: linker-generated assets_ROM_END    */
    int supported;       /* 1 = validated and accepted by this build      */
} DkrRevision;

/*
 * The five released revisions.
 *
 *   name/country/revision/crc  <- the decomp's own src/hasm/header.s.
 *   lutStart/lutEnd            <- the decomp's ver/splat/dkr.<build>.yaml
 *                                 `assets.lut` and `assets` segment starts.
 *
 * Decompilation METADATA (published offsets and header constants), not ROM
 * content. Nothing here is extracted from a ROM body.
 *
 * MIRRORED IN dist/web/rom-id.js — tests/check_rom_revision.py parses both tables
 * and fails if they differ, so edit both or neither.
 */
static const DkrRevision kDkrRevisions[] = {
    { "US 1.0 (NTSC-U, Rev 0)",     "us.v77",  'E', 0x0, 0x53D440E7, 0x7519B011, 0x0ECB60, 0x0ECC30, 0xAC9630, 1 },
    { "European (PAL, Rev 0)",      "pal.v77", 'P', 0x0, 0xFD73F775, 0x9724755A, 0x0ECBF0, 0x0ECCC0, 0xAC96C0, 0 },
    { "Japanese (NTSC-J)",          "jpn.v79", 'J', 0x0, 0x7435C9BB, 0x39763CF4, 0x0EE5D0, 0x0EE6A0, 0xB8E4E0, 0 },
    { "US 1.1 (NTSC-U, Rev 1)",     "us.v80",  'E', 0x1, 0xE402430D, 0xD2FCFC9D, 0x0ED0E0, 0x0ED1B0, 0xB8CFD0, 1 },
    { "European 1.1 (PAL, Rev 1)",  "pal.v80", 'P', 0x1, 0x596E145B, 0xF7D9879F, 0x0ED170, 0x0ED240, 0xB8D060, 1 },
};
#define DKR_REVISION_COUNT ((int) (sizeof(kDkrRevisions) / sizeof(kDkrRevisions[0])))

static uint32_t rd_be32(const uint8_t *p) {
    return ((uint32_t) p[0] << 24) | ((uint32_t) p[1] << 16) | ((uint32_t) p[2] << 8) | (uint32_t) p[3];
}

void dkr_rom_supported_list(char *buf, size_t bufLen) {
    int i, first = 1;
    size_t used = 0;

    if (bufLen == 0) {
        return;
    }
    buf[0] = '\0';
    for (i = 0; i < DKR_REVISION_COUNT; i++) {
        int n;
        if (!kDkrRevisions[i].supported) {
            continue;
        }
        n = snprintf(buf + used, bufLen - used, "%s%s (%s)", first ? "" : " and ",
                     kDkrRevisions[i].name, kDkrRevisions[i].build);
        if (n < 0 || (size_t) n >= bufLen - used) {
            break;
        }
        used += (size_t) n;
        first = 0;
    }
    buf[bufLen - 1] = '\0';
}

const char *dkr_rom_normalize_byte_order(uint8_t *data, uint32_t size) {
    const char *order;
    uint32_t i;

    if (data == NULL || size < 0x40u) {
        return NULL;
    }
    /* .v64 — every 16-bit halfword byteswapped: 37 80 40 12 */
    if (data[0] == 0x37 && data[1] == 0x80 && data[2] == 0x40 && data[3] == 0x12) {
        for (i = 0; i + 1 < size; i += 2) {
            uint8_t t = data[i];
            data[i] = data[i + 1];
            data[i + 1] = t;
        }
        order = "v64";
    /* .n64 — every 32-bit word reversed: 40 12 37 80 */
    } else if (data[0] == 0x40 && data[1] == 0x12 && data[2] == 0x37 && data[3] == 0x80) {
        for (i = 0; i + 3 < size; i += 4) {
            uint8_t a = data[i], b = data[i + 1], c = data[i + 2], d = data[i + 3];
            data[i] = d;
            data[i + 1] = c;
            data[i + 2] = b;
            data[i + 3] = a;
        }
        order = "n64";
    } else {
        order = "z64";
    }
    /* Whatever happened above, the result must now be big-endian. */
    if (data[0] != 0x80 || data[1] != 0x37 || data[2] != 0x12 || data[3] != 0x40) {
        return NULL;
    }
    return order;
}

static int dkr_title_matches(const uint8_t *hdr) {
    static const char expected[] = "Diddy Kong Racing";
    size_t i;
    for (i = 0; i < sizeof(expected) - 1u; i++) {
        unsigned char actual = hdr[HDR_TITLE + i];
        unsigned char wanted = (unsigned char) expected[i];
        if (actual >= 'A' && actual <= 'Z') actual = (unsigned char)(actual + ('a' - 'A'));
        if (wanted >= 'A' && wanted <= 'Z') wanted = (unsigned char)(wanted + ('a' - 'A'));
        if (actual != wanted) return 0;
    }
    /* Retail title is space padded. Permit NUL padding used by rebuilt dumps,
     * but never accept arbitrary trailing bytes as a title substring. */
    for (; i < HDR_TITLE_LEN; i++) {
        if (hdr[HDR_TITLE + i] != ' ' && hdr[HDR_TITLE + i] != 0) return 0;
    }
    return 1;
}

static int revision_index_for_build(const char *build) {
    int i;
    if (build == NULL || build[0] == '\0') return -1;
    for (i = 0; i < DKR_REVISION_COUNT; i++) {
        if (strcmp(kDkrRevisions[i].build, build) == 0) return i;
    }
    return -1;
}

static void dkr_rom_identify_internal(const uint8_t *hdr,
                                      const char *expectedBuild,
                                      DkrRomId *out) {
    int i, row = -1;
    char country;
    uint8_t revision;

    memset(out, 0, sizeof(*out));
    /* DKR_ROM_SUPPORTED is the zero value, so a cleared struct claims the
     * strongest verdict. Refusal is the only safe default. */
    out->verdict = DKR_ROM_NOT_DKR;
    if (hdr == NULL) return;

    out->crc1 = rd_be32(hdr + HDR_CRC1);
    out->crc2 = rd_be32(hdr + HDR_CRC2);
    out->version = hdr[HDR_VERSION];
    out->gameCode[0] = (char) hdr[HDR_MEDIA];
    out->gameCode[1] = (char) hdr[HDR_CART_ID];
    out->gameCode[2] = (char) hdr[HDR_CART_ID + 1];
    out->gameCode[3] = (char) hdr[HDR_COUNTRY];
    out->gameCode[4] = '\0';
    for (i = 0; i < HDR_TITLE_LEN; i++) {
        unsigned char c = hdr[HDR_TITLE + i];
        out->title[i] = (c >= 0x20 && c < 0x7F) ? (char) c : '?';
    }
    out->title[HDR_TITLE_LEN] = '\0';

    /* 1. CRC pair remains decisive and takes priority over every header hint. */
    for (i = 0; i < DKR_REVISION_COUNT; i++) {
        if (kDkrRevisions[i].crc1 == out->crc1 &&
            kDkrRevisions[i].crc2 == out->crc2) {
            row = i;
            out->matchedByCrc = 1;
            break;
        }
    }

    /* 2. A changed ROM header is admissible only with a DKR title and a
     * coherent NTSC-U/PAL country + low revision nibble. The cart-id and high
     * nibble are intentionally ignored for these two regions: mods frequently
     * rewrite them (for example NEDE/0x10) while retaining the DKR title. The
     * Japanese profile remains outside this modified-ROM path. */
    if (row < 0) {
        int cartIdIsDkr;
        int modifiedRegion;
        if (hdr[HDR_MEDIA] != 'N' || !dkr_title_matches(hdr)) {
            out->verdict = DKR_ROM_NOT_DKR;
            return;
        }
        country = (char) hdr[HDR_COUNTRY];
        revision = (uint8_t)(hdr[HDR_VERSION] & 0x0Fu);
        cartIdIsDkr = hdr[HDR_CART_ID] == 'D' && hdr[HDR_CART_ID + 1] == 'Y';
        modifiedRegion = country == 'E' || country == 'P';
        if (!modifiedRegion && !cartIdIsDkr) {
            out->verdict = DKR_ROM_NOT_DKR;
            return;
        }

        if (expectedBuild != NULL && expectedBuild[0] != '\0') {
            int expectedRow = revision_index_for_build(expectedBuild);
            if (expectedRow < 0 || kDkrRevisions[expectedRow].country != country ||
                kDkrRevisions[expectedRow].revision != revision) {
                out->verdict = DKR_ROM_UNKNOWN_REVISION;
                return;
            }
            row = expectedRow;
        } else {
            for (i = 0; i < DKR_REVISION_COUNT; i++) {
                if (kDkrRevisions[i].country == country &&
                    kDkrRevisions[i].revision == revision) {
                    row = i;
                    break;
                }
            }
        }
        if (row < 0) {
            out->verdict = DKR_ROM_UNKNOWN_REVISION;
            return;
        }
    }

    out->revisionName = kDkrRevisions[row].name;
    out->decompBuild = kDkrRevisions[row].build;
    out->assetLutStart = kDkrRevisions[row].lutStart;
    out->assetLutEnd = kDkrRevisions[row].lutEnd;
    out->assetLutCount = 0u;
    out->romEnd = kDkrRevisions[row].romEnd;
    out->validatedRomEnd = kDkrRevisions[row].romEnd;
    out->refCrc1 = kDkrRevisions[row].crc1;
    out->refCrc2 = kDkrRevisions[row].crc2;
    out->verdict = kDkrRevisions[row].supported ? DKR_ROM_SUPPORTED : DKR_ROM_OTHER_REVISION;
}

void dkr_rom_identify(const uint8_t *hdr, DkrRomId *out) {
    if (out == NULL) return;
    dkr_rom_identify_internal(hdr, NULL, out);
}

void dkr_rom_identify_for_build(const uint8_t *hdr, const char *expectedBuild,
                                DkrRomId *out) {
    if (out == NULL) return;
    dkr_rom_identify_internal(hdr, expectedBuild, out);
}

void dkr_rom_describe(const DkrRomId *id, const char *path, char *buf, size_t bufLen) {
    const char *p = (path != NULL) ? path : "that file";
    char supported[192];

    if (bufLen == 0) {
        return;
    }
    dkr_rom_supported_list(supported, sizeof(supported));

    switch (id->verdict) {
    case DKR_ROM_SUPPORTED:
        if (id->matchedByCrc) {
            snprintf(buf, bufLen, "%s is %s (%s) - a revision this build supports.", p,
                     id->revisionName, id->decompBuild);
        } else {
            /* Identification is intentionally richer than acceptance. The full
             * image validator decides whether an explicit developer override is
             * allowed; this sentence must never promise that boot will continue. */
            snprintf(buf, bufLen,
                     "%s has a %s header (%s) but its CRC1/CRC2 (0x%08X / 0x%08X) do not match "
                     "that revision's reference pair (0x%08X / 0x%08X) - a modified or "
                     "imperfect dump. Use a clean reference image, or enable the explicit "
                     "modified-ROM developer override.",
                     p, id->revisionName, id->decompBuild, id->crc1, id->crc2, id->refCrc1,
                     id->refCrc2);
        }
        break;
    case DKR_ROM_OTHER_REVISION:
        /* Deliberately not a prediction about whether it can run: a real DKR ROM
         * is refused when its revision is outside the explicitly audited set.
         * For example, PAL 1.0 and Japan need their own language/save checks; this
         * build is compiled for REGION_NA and must not infer compatibility from
         * the existence of per-revision LUT offsets. */
        snprintf(buf, bufLen,
                 "%s is the %s release of Diddy Kong Racing (decomp build %s), which this build "
                 "does not support: it is compiled for %s. Other revisions are refused rather "
                 "than run because they are unvalidated against this build's asset "
                 "assumptions - see docs/ROM_REVISIONS.md.",
                 p, id->revisionName, id->decompBuild, supported);
        break;
    case DKR_ROM_UNKNOWN_REVISION:
        snprintf(buf, bufLen,
                 "%s is a Diddy Kong Racing cartridge (game code \"%s\", version 0x%02X) but not a "
                 "revision this build recognises; it supports %s.",
                 p, id->gameCode, (unsigned) id->version, supported);
        break;
    case DKR_ROM_NOT_DKR:
    default:
        snprintf(buf, bufLen,
                 "%s is an N64 ROM but not Diddy Kong Racing (game code \"%s\", internal title "
                 "\"%s\"); this build supports %s.",
                 p, id->gameCode, id->title, supported);
        break;
    }
    buf[bufLen - 1] = '\0';
}
