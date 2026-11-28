/**
 * rom_io.c — load a validated Diddy Kong Racing ROM image and serve DMA from it.
 *
 * DKR accesses cart data via osPiStartDma; on native every DMA becomes a memcpy
 * out of this in-memory image (see stubs_dkr.c osPiStartDma). The ROM bytes are
 * kept as raw big-endian .z64 bytes — per-asset byteswap is a separate later
 * workstream and is NOT done here.
 *
 * The load gate runs in this order, and the order matters:
 *
 *   1. SIZE      — clean reference images are 12 MiB exactly; managed mods may
 *                  use a variable size inside the 64 MiB N64 cartridge range.
 *                  Their revision-specific LUT terminator supplies the runtime
 *                  asset end, and every referenced offset is checked in-file.
 *   2. BYTE ORDER — a .v64/.n64 image is converted IN PLACE to .z64 order here,
 *                  before anything reads a single field. Accepting a byteswapped
 *                  image without converting it would be worse than rejecting it:
 *                  the engine would read every asset through a transposition and
 *                  produce silent garbage. Byte-order parity is locked by
 *                  tests/check_rom_revision.py.
 *   3. REVISION  — CRC1/CRC2 first, then the narrow title/country/revision
 *                  fallback in rom_id.c. Modified XDelta images are pinned to the
 *                  clean base revision and must expose a complete dynamic master
 *                  LUT plus the required in-range asset tables.
 */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include "platform_os.h"
#include "fs_utf8.h"
#include "rom_id.h"
#include "rom_validation.h"
#include "address_domains.h"

uint8_t *g_romData = NULL;
uint32_t g_romSize = 0;
static int s_sourceTvType = 1;
static int s_sourceIsEuropean = 0;
/* Epoch-scoped NTSC identity for online sessions.  The two supported ROM
 * revisions carry byte-identical race payloads, so an online epoch can (and,
 * for cross-region convergence, must) present the NTSC identity -- tv_type 1,
 * 60 Hz fields -- to every per-epoch latch regardless of the loaded region.
 * The launcher's online engine-boot lanes arm this immediately before
 * mdkr64_engine_boot() and clear it when that boot returns, so offline epochs
 * in the same process always re-latch the ROM's authentic values.  It is a
 * separate flag rather than a write to s_sourceTvType because platformInitRom
 * re-derives that from the ROM on every load (below) and would clobber a
 * direct write.  platform_source_is_european() is intentionally never
 * overridden: language/provenance follow the real cartridge.
 * Ordering contract: this plain int is armed before the engine thread spawns
 * and cleared after the blocking boot returns, so no reader ever races the
 * writer -- there is no concurrent access to it by construction.
 * Known osTvType-follower to revisit: Controller Pak gameCode selection
 * (in game/src/save_data.c) would file under the NTSC code during
 * an online epoch; unreachable today (the online flow never opens the pak and
 * the TT-ghost path is region-agnostic), but revisit if any online mode adds
 * pak I/O. */
static int s_ntscIdentityOverride = 0;

int platform_source_tv_type(void) {
    return s_ntscIdentityOverride ? 1 : s_sourceTvType;
}

int platform_source_field_hz(void) {
    return platform_source_tv_type() == 0 ? 50 : 60;
}

int platform_source_is_european(void) {
    return s_sourceIsEuropean;
}

void platform_source_set_ntsc_identity_override(int armed) {
    s_ntscIdentityOverride = armed ? 1 : 0;
}

int platform_source_ntsc_identity_override(void) {
    return s_ntscIdentityOverride;
}

/* Online-epoch predicate.  The NTSC identity override above is armed by exactly
 * the launcher's online engine-boot lanes, so "the override is armed" and "this
 * is an online engine epoch" are the SAME fact; the pacer reads that fact under
 * this name to pin the online authored cadence (platform_sdl_min.c).  Coupling
 * contract: every online engine-boot lane MUST arm the override.  A lane that
 * forgets loses BOTH the NTSC source identity AND the cadence guard at once -- a
 * PAL endpoint then fails LOUD (its 25 Hz race is rejected at admission against
 * the 30 Hz manifest), while a US endpoint fails SILENT (identity is already
 * NTSC, but a config-file Simulation.Cadence=enhanced would no longer be pinned
 * back to original). */
int platform_online_epoch(void) {
    return s_ntscIdentityOverride;
}

int platformInitRom(const char *path) {
    s_sourceTvType = 1;
    s_sourceIsEuropean = 0;
    FILE *f = mdkr_fopen_utf8(path, "rb");
    if (!f) {
        fprintf(stderr, "[ROM] Failed to open: %s\n", path);
        return -1;
    }
    fseek(f, 0, SEEK_END);
    long size = ftell(f);
    rewind(f);
    if (size <= 0) {
        fprintf(stderr, "[ROM] Could not size: %s\n", path);
        fclose(f);
        return -1;
    }
    /* --- 1. Size (byte-order independent, so it can be checked first). ------ */
    {
        DkrRomValidationOptions sizePolicy = dkr_rom_validation_options_from_env();
        if (size <= 0 || (uint64_t)size > DKR_ROM_MAX_SIZE_BYTES ||
            (!sizePolicy.allowModified && (uint64_t)size != DKR_ROM_SIZE_BYTES)) {
            fprintf(stderr,
                    "[ROM] %s is %ld bytes. A clean base ROM must be exactly 12 MiB; "
                    "a managed DKR mod must be 4-byte aligned and no larger than 64 MiB.\n",
                    path, size);
            fclose(f);
            return -1;
        }
    }
    g_romData = (uint8_t *)malloc((size_t)size);
    if (!g_romData) {
        fprintf(stderr, "[ROM] malloc(%ld) failed\n", size);
        fclose(f);
        return -1;
    }
    size_t rd = fread(g_romData, 1, (size_t)size, f);
    fclose(f);
    if ((long)rd != size) {
        fprintf(stderr, "[ROM] short read: %zu of %ld\n", rd, size);
        free(g_romData);
        g_romData = NULL;
        return -1;
    }
    g_romSize = (uint32_t)size;

    /* --- 2-5. Authoritative image validation. -------------------------------
     * This same pure validator runs in the launcher before a candidate is
     * persisted. It runs again here because the selected file can be replaced
     * on disk between the user's validation and Play. */
    {
        DkrRomValidation validation;
        DkrRomValidationOptions options = dkr_rom_validation_options_from_env();
        DkrRomId *id;
        char msg[1024]; /* matches DkrRomValidation.message; see rom_validation.h */
        /* MDKR_ROM_ANY_REVISION=1 downgrades the refusal to a warning. This is an
         * INVESTIGATION hook, not a compatibility switch: it is how the
         * per-revision failure taxonomy in docs/ROM_REVISIONS.md was measured and
         * how it can be re-measured. Official US 1.0, US 1.1 and PAL 1.1 builds
         * get their own LUT offsets in the validated path. Unsupported regions or
         * revisions accepted through this override remain unverified and must not
         * be presented to users as playable. */
        if (!dkr_rom_validate_image(g_romData, g_romSize, path, &options,
                                    &validation)) {
            fprintf(stderr, "[ROM] %s\n", validation.message);
            free(g_romData); g_romData = NULL; g_romSize = 0;
            return -1;
        }
        id = &validation.id;
#if defined(VERSION_us_v77)
        printf("[ENGINE] Compiled game-code profile: US 1.0 (VERSION_us_v77)\n");
# if defined(__ANDROID__)
        printf("[ENGINE] Runtime image: libmain_us10.so\n");
# endif
#else
        printf("[ENGINE] Compiled game-code profile: v80 (VERSION_us_v80; US 1.1/EU 1.1 asset profile)\n");
# if defined(__ANDROID__)
        printf("[ENGINE] Runtime image: libmain.so\n");
# endif
#endif
        printf("[ENGINE] Validated ROM revision: %s (%s)\n",
               id->revisionName != NULL ? id->revisionName : "unknown",
               id->decompBuild != NULL ? id->decompBuild : "unknown");
        dkr_rom_describe(id, path, msg, sizeof(msg));
        if (strcmp(validation.byteOrder, "z64") != 0) {
            printf("[ROM] %s is a .%s image - converted to big-endian .z64 order on load.\n",
                   path, validation.byteOrder);
        }
        if (id->verdict != DKR_ROM_SUPPORTED) {
            fprintf(stderr, "[ROM] %s\n", msg);
            fprintf(stderr, "[ROM] MDKR_ROM_ANY_REVISION=1 - loading it anyway. This revision is "
                            "UNVALIDATED; see docs/ROM_REVISIONS.md.\n");
        } else if (!id->matchedByCrc) {
            fprintf(stderr, "[ROM] WARNING: %s\n", msg);
        } else {
            /* Print the SAME sentence dkr_rom_describe() produces on every path,
             * accept included: tests/check_rom_revision.py compares it against the
             * browser mirror's character for character, and an accept path with its
             * own bespoke wording would be the one case that drifts unnoticed. */
            printf("[ROM] %s\n", msg);
        }
        if (options.allowModified &&
            ((dkr_rom_reference_sha256(id->decompBuild) != NULL &&
              strcmp(validation.sha256, dkr_rom_reference_sha256(id->decompBuild)) != 0) ||
             (dkr_rom_reference_sha1(id->decompBuild) != NULL &&
              strcmp(validation.sha1, dkr_rom_reference_sha1(id->decompBuild)) != 0))) {
            fprintf(stderr,
                    "[ROM] WARNING: modified %s image accepted because "
                    "MDKR_ROM_ALLOW_MODIFIED=1 (SHA-256 %s, SHA-1 %s).\n",
                    id->decompBuild, validation.sha256,
                    validation.sha1[0] ? validation.sha1 : "n/a");
        } else if (dkr_rom_reference_sha256(id->decompBuild) != NULL) {
            printf("[ROM] SHA-256 %s (verified)\n", validation.sha256);
        } else if (dkr_rom_reference_sha1(id->decompBuild) != NULL) {
            printf("[ROM] SHA-1 %s (verified)\n", validation.sha1);
        }

        /* Publish the dynamically selected master LUT only after the full image
         * and all required tables have passed validation. The validator first
         * probes this build's retail offset, then scans aligned positions for a
         * relocated table. This remains the sole writer; zero-initialized globals
         * cannot be consumed before platformInitRom completes. */
        if (id->assetLutStart != 0u) {
            const char *compiledProfile;
            const char *runtimeImage;
            const char *integrityStatus = "reference-digest-not-verified";
            const char *referenceSha1 = dkr_rom_reference_sha1(id->decompBuild);
            const char *referenceSha256 = dkr_rom_reference_sha256(id->decompBuild);
            extern MdkrRomOffset gDkrAssetsLutStart, gDkrAssetsLutEnd;
            extern MdkrRomOffset gDkrRomEnd;
            gDkrAssetsLutStart = id->assetLutStart;
            gDkrAssetsLutEnd = id->assetLutEnd;
            gDkrRomEnd = id->validatedRomEnd != 0u ? id->validatedRomEnd : id->romEnd;
            printf("[ROM] asset LUT 0x%06X..0x%06X, linker end 0x%06X, validated asset end 0x%06X (%s)\n",
                   id->assetLutStart, id->assetLutEnd, id->romEnd,
                   (uint32_t)gDkrRomEnd, id->decompBuild);
#if defined(VERSION_us_v77)
            compiledProfile = "us.v77";
# if defined(__ANDROID__)
            runtimeImage = "libmain_us10.so";
# else
            runtimeImage = "host-build";
# endif
#else
            compiledProfile = "us.v80";
# if defined(__ANDROID__)
            runtimeImage = "libmain.so";
# else
            runtimeImage = "host-build";
# endif
#endif
            if (referenceSha1 != NULL && strcmp(validation.sha1, referenceSha1) == 0) {
                integrityStatus = "sha1-verified";
            } else if (referenceSha256 != NULL &&
                       strcmp(validation.sha256, referenceSha256) == 0) {
                integrityStatus = "sha256-verified";
            } else if (options.allowModified &&
                       (referenceSha1 != NULL || referenceSha256 != NULL)) {
                integrityStatus = "modified-image-override";
            } else if (options.allowAnyRevision) {
                integrityStatus = "unverified-revision-override";
            }
            printf("[BOOT] stage=rom-validation result=success file=%s compiled_profile=%s runtime_image=%s revision=%s build=%s integrity=%s lut_start=0x%06X lut_end=0x%06X rom_end=0x%06X\n",
                   path != NULL ? path : "(unknown)", compiledProfile, runtimeImage,
                   id->revisionName != NULL ? id->revisionName : "unknown",
                   id->decompBuild != NULL ? id->decompBuild : "unknown",
                   integrityStatus, id->assetLutStart, id->assetLutEnd,
                   (uint32_t)gDkrRomEnd);
            fflush(stdout);
        } else {
            fprintf(stderr, "[ROM] Invalid revision bounds for %s.\n",
                    id->decompBuild != NULL ? id->decompBuild : "unknown revision");
            free(g_romData); g_romData = NULL; g_romSize = 0;
            return -1;
        }
        /*
         * The compiled game code supports the byte-identical PAL v80 payload,
         * but its authored timing remains PAL. CRC-selected decompBuild is
         * stronger evidence than a possibly modified header; the country byte
         * remains the fallback for a supported modified build.
         */
        s_sourceTvType =
            (id->decompBuild != NULL &&
             strncmp(id->decompBuild, "pal.", 4) == 0) ||
                    id->gameCode[3] == 'P'
                ? 0
                : 1;
        /* The launcher/engine validation above has accepted this exact known
         * revision (including its full-image validation policy).  Language
         * choice must follow that identity, rather than generic PAL timing or
         * a country byte which a modified image can carry independently. */
        s_sourceIsEuropean = id->verdict == DKR_ROM_SUPPORTED &&
                             id->decompBuild != NULL &&
                             strcmp(id->decompBuild, "pal.v80") == 0;
        /* The getters below honour the online NTSC identity, so an armed
         * epoch prints the clock every per-epoch latch will actually consume;
         * the second line keeps the loaded ROM's true region observable. */
        printf("[ROM] source video: %s (%d Hz fields)\n",
               platform_source_tv_type() == 0 ? "PAL" : "NTSC",
               platform_source_field_hz());
        if (s_ntscIdentityOverride) {
            printf("[ROM] source identity: NTSC override armed for this "
                   "session (ROM region %s)\n",
                   s_sourceTvType == 0 ? "PAL" : "NTSC");
        }
        printf("[ROM] CRC1 %08X CRC2 %08X\n", id->crc1, id->crc2);
    }

    printf("[ROM] Loaded %u bytes (%.1f MB) from %s\n",
           g_romSize, (float)g_romSize / (1024.0f * 1024.0f), path);
    return 0;
}

int platform_rom_read(uint32_t romOffset, void *dst, int32_t len) {
    uint64_t end;

    if (len == 0) {
        return 0;
    }
    if (!g_romData || dst == NULL || len < 0) {
        fprintf(stderr, "[ROM] Invalid DMA request off=0x%x dst=%p len=%d\n",
                romOffset, dst, len);
        return -1;
    }
    end = (uint64_t)romOffset + (uint32_t)len;
    if (romOffset >= g_romSize || end > g_romSize) {
        fprintf(stderr, "[ROM] DMA range 0x%x..0x%llx exceeds ROM size 0x%x\n",
                romOffset, (unsigned long long)end, g_romSize);
        memset(dst, 0, (size_t)len);
        return -1;
    }
    memcpy(dst, g_romData + romOffset, (size_t)len);
    return 0;
}

void platform_rom_shutdown(void) {
    free(g_romData);
    g_romData = NULL;
    g_romSize = 0;
    s_sourceTvType = 1;
    s_sourceIsEuropean = 0;
}
