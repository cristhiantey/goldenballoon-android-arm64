/** See rom_validation.h.
 * clean base ROM must be exactly 12 MiB; Variable-size images are accepted only
 * for managed, structurally validated DKR mods, up to the 64 MiB N64 limit.
 */
#include "rom_validation.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

static uint32_t read_be32(const uint8_t *bytes) {
    return ((uint32_t)bytes[0] << 24) | ((uint32_t)bytes[1] << 16) |
           ((uint32_t)bytes[2] << 8) | (uint32_t)bytes[3];
}

#define DKR_ASSET_LUT_BYTES 0xD0u
#define DKR_RETAIL_LUT_SECTIONS 50u
#define DKR_MAX_LUT_SECTIONS 512u
#define DKR_TEXT_MAX_ENTRY_BYTES 960u
#define DKR_AUDIO_TABLE_ENTRIES 13u

typedef struct DkrLutCandidate {
    uint32_t start;
    uint32_t end;
    uint32_t count;
    uint32_t validatedEnd;
} DkrLutCandidate;

static void set_reason(char *reason, size_t reasonSize, const char *message) {
    if (reason != NULL && reasonSize != 0u) {
        (void)snprintf(reason, reasonSize, "%s", message != NULL ? message : "LUT inválida");
    }
}

static int inspect_lut_candidate(const uint8_t *data, uint32_t size,
                                 uint32_t start, uint32_t minimumRomEnd,
                                 DkrLutCandidate *candidate) {
    uint32_t count;
    uint32_t previous = 0u;
    uint32_t i;
    uint64_t tableBytes;
    uint64_t lutEnd64;
    uint64_t effectiveEnd;

    if (data == NULL || candidate == NULL || start > size ||
        (uint64_t)start + DKR_ASSET_LUT_BYTES > size) return 0;
    count = read_be32(data + start);
    if (count == 0u || count > DKR_MAX_LUT_SECTIONS) return 0;
    tableBytes = ((uint64_t)count + 2u) * sizeof(uint32_t);
    if (tableBytes > DKR_ASSET_LUT_BYTES) return 0;
    if (read_be32(data + start + sizeof(uint32_t)) != 0u) return 0;

    lutEnd64 = (uint64_t)start + DKR_ASSET_LUT_BYTES;
    for (i = 0u; i <= count; i++) {
        uint64_t entryOffset = (uint64_t)start + (uint64_t)(i + 1u) * 4u;
        uint32_t offset;
        if (entryOffset + 4u > lutEnd64) return 0;
        offset = read_be32(data + (size_t)entryOffset);
        if (offset < previous || (uint64_t)offset > (uint64_t)size - lutEnd64) return 0;
        previous = offset;
    }

    effectiveEnd = lutEnd64 + previous;
    if (minimumRomEnd == 0u || minimumRomEnd > size ||
        effectiveEnd > size || effectiveEnd > DKR_ROM_MAX_SIZE_BYTES ||
        effectiveEnd > UINT32_MAX) return 0;

    candidate->start = start;
    candidate->end = (uint32_t)lutEnd64;
    candidate->count = count;
    candidate->validatedEnd = (uint32_t)effectiveEnd;
    return 1;
}

int dkr_rom_locate_lut(const uint8_t *data, uint32_t size, DkrRomId *id,
                       char *reason, size_t reasonSize) {
    DkrLutCandidate candidate;
    DkrLutCandidate selectedRetail;
    DkrLutCandidate selectedAny;
    uint32_t start;
    uint32_t retailStart;
    unsigned retailSections = 0u;
    unsigned anySections = 0u;

    if (data == NULL || id == NULL || id->decompBuild == NULL || size < DKR_ASSET_LUT_BYTES) {
        set_reason(reason, reasonSize, "No se puede localizar la LUT: ROM o revisión base no válida.");
        return 0;
    }
    if (id->romEnd == 0u || id->romEnd > size) {
        set_reason(reason, reasonSize, "Tamaño insuficiente: ROM_END de la revisión base queda fuera del archivo.");
        return 0;
    }

    /* First preference is the linker-reported retail location for the selected
     * base build. All released DKR revisions use a 0xD0-byte master LUT span. */
    retailStart = id->assetLutStart;
    if (inspect_lut_candidate(data, size, retailStart, id->romEnd, &candidate)) {
        id->assetLutStart = candidate.start;
        id->assetLutEnd = candidate.end;
        id->assetLutCount = candidate.count;
        id->validatedRomEnd = candidate.validatedEnd;
        set_reason(reason, reasonSize, "");
        return 1;
    }

    /* Modified ROMs can relocate the table. Scan only 4-byte-aligned offsets;
     * candidate inspection is entirely bounds checked and reads no ROM pointers. */
    for (start = 0u; (uint64_t)start + DKR_ASSET_LUT_BYTES <= size; start += 4u) {
        if (start == retailStart) continue;
        if (!inspect_lut_candidate(data, size, start, id->romEnd, &candidate)) continue;
        if (candidate.count == DKR_RETAIL_LUT_SECTIONS) {
            retailSections++;
            if (retailSections == 1u) selectedRetail = candidate;
        } else {
            anySections++;
            if (anySections == 1u) selectedAny = candidate;
        }
    }

    if (retailSections > 1u) {
        set_reason(reason, reasonSize, "LUT ambigua: se encontraron varias tablas maestras completas con 50 secciones.");
        return 0;
    }
    if (retailSections == 1u) {
        /* A unique retail-shaped table is more trustworthy than other candidates. */
        candidate = selectedRetail;
    } else if (anySections == 1u) {
        candidate = selectedAny;
    } else if (anySections > 1u) {
        set_reason(reason, reasonSize, "LUT ambigua: hay varias tablas válidas y ninguna coincide con las 50 secciones retail.");
        return 0;
    } else {
        set_reason(reason, reasonSize, "LUT truncada o no encontrada: no hay una tabla maestra completa, monótona y dentro del tamaño de ROM.");
        return 0;
    }

    id->assetLutStart = candidate.start;
    id->assetLutEnd = candidate.end;
    id->assetLutCount = candidate.count;
    id->validatedRomEnd = candidate.validatedEnd;
    set_reason(reason, reasonSize, "");
    return 1;
}

static int section_bounds_from_lut(const uint8_t *data, uint32_t size,
                                   const DkrRomId *id, uint32_t section,
                                   uint32_t *sectionSize) {
    uint32_t start;
    uint32_t end;
    uint64_t absoluteEnd;
    if (section >= id->assetLutCount ||
        (uint64_t)id->assetLutStart + ((uint64_t)section + 3u) * 4u > id->assetLutEnd) return 0;
    start = read_be32(data + id->assetLutStart + (section + 1u) * 4u);
    end = read_be32(data + id->assetLutStart + (section + 2u) * 4u);
    absoluteEnd = (uint64_t)id->assetLutEnd + end;
    if (end < start || absoluteEnd > id->validatedRomEnd || absoluteEnd > size) return 0;
    if (sectionSize != NULL) *sectionSize = end - start;
    return 1;
}

static int validate_text_and_model_indices(const uint8_t *data, uint32_t size,
                                           const DkrRomId *id,
                                           uint32_t gameTextSize,
                                           uint32_t gameTextTableSize,
                                           uint32_t objectModelTableSize,
                                           uint32_t objectModelsSize,
                                           char *reason, size_t reasonSize) {
    uint32_t gameTextTableStart;
    uint32_t objectModelTableStart;
    uint32_t words;
    uint32_t i;
    uint32_t previous;
    int terminatorFound;

    if ((gameTextTableSize & 3u) != 0u || gameTextTableSize < 12u ||
        (objectModelTableSize & 3u) != 0u || objectModelTableSize < 12u) {
        set_reason(reason, reasonSize, "Las tablas de texto/modelos están truncadas o no están alineadas a 4 bytes.");
        return 0;
    }
    gameTextTableStart = read_be32(data + id->assetLutStart + 8u * 4u);
    words = gameTextTableSize / 4u;
    previous = 0u;
    terminatorFound = 0;
    for (i = 0u; i < words; i++) {
        uint32_t raw = read_be32(data + id->assetLutEnd + gameTextTableStart + i * 4u);
        uint32_t offset;
        if (raw == UINT32_MAX) {
            terminatorFound = 1;
            break;
        }
        offset = raw & 0x00FFFFFFu;
        if (offset > gameTextSize || (i != 0u && offset < previous) ||
            (i != 0u && offset - previous >= DKR_TEXT_MAX_ENTRY_BYTES)) {
            set_reason(reason, reasonSize, "GAME_TEXT_TABLE contiene un índice desordenado o un rango fuera de GAME_TEXT/960 bytes.");
            return 0;
        }
        previous = offset;
    }
    if (!terminatorFound || i < 2u) {
        set_reason(reason, reasonSize, "GAME_TEXT_TABLE no contiene suficientes índices ni su terminador dentro de la sección.");
        return 0;
    }

    objectModelTableStart = read_be32(data + id->assetLutStart + 29u * 4u);
    words = objectModelTableSize / 4u;
    previous = 0u;
    terminatorFound = 0;
    for (i = 0u; i < words; i++) {
        uint32_t offset = read_be32(data + id->assetLutEnd + objectModelTableStart + i * 4u);
        if (offset == UINT32_MAX) {
            terminatorFound = 1;
            break;
        }
        if (offset > objectModelsSize || (i != 0u &&
            (offset < previous || offset - previous < 8u))) {
            set_reason(reason, reasonSize, "OBJECT_MODELS_TABLE contiene un índice fuera de OBJECT_MODELS o un modelo menor de 8 bytes.");
            return 0;
        }
        previous = offset;
    }
    if (!terminatorFound || i < 2u || previous > objectModelsSize) {
        set_reason(reason, reasonSize, "OBJECT_MODELS_TABLE carece de offsets utilizables o de su terminador dentro de la sección.");
        return 0;
    }
    (void)size;
    set_reason(reason, reasonSize, "");
    return 1;
}

static int validate_required_asset_sections(const uint8_t *data, uint32_t size,
                                            const DkrRomId *id,
                                            char *reason, size_t reasonSize) {
    /* Indices mirror AssetSectionsEnum in game/include/asset_enums.h. */
    static const uint32_t requiredSections[] = {
        6u, 7u,       /* ASSET_GAME_TEXT, ASSET_GAME_TEXT_TABLE */
        28u, 29u,     /* ASSET_OBJECT_MODELS_TABLE, ASSET_OBJECT_MODELS */
        33u, 34u,     /* ASSET_OBJECT_HEADERS_TABLE, ASSET_OBJECTS */
        38u, 39u      /* ASSET_AUDIO_TABLE, ASSET_AUDIO */
    };
    size_t i;
    uint32_t gameTextSize = 0u;
    uint32_t gameTextTableSize = 0u;
    uint32_t objectModelTableSize = 0u;
    uint32_t objectModelsSize = 0u;
    uint32_t audioTableSize = 0u;
    uint32_t audioSize = 0u;
    uint32_t previous = 0u;
    uint32_t audioOffsets[DKR_AUDIO_TABLE_ENTRIES];
    uint32_t item;

    for (i = 0u; i < sizeof(requiredSections) / sizeof(requiredSections[0]); i++) {
        uint32_t sectionSize = 0u;
        if (!section_bounds_from_lut(data, size, id, requiredSections[i], &sectionSize) ||
            sectionSize == 0u) {
            set_reason(reason, reasonSize, "Falta una sección obligatoria de audio, texto o modelos, o su rango queda fuera de la ROM.");
            return 0;
        }
        switch (requiredSections[i]) {
            case 6u: gameTextSize = sectionSize; break;
            case 7u: gameTextTableSize = sectionSize; break;
            case 28u: objectModelTableSize = sectionSize; break;
            case 29u: objectModelsSize = sectionSize; break;
            case 38u: audioTableSize = sectionSize; break;
            case 39u: audioSize = sectionSize; break;
            default: break;
        }
    }
    if (id->assetLutCount <= 39u ||
        audioTableSize < DKR_AUDIO_TABLE_ENTRIES * 4u || audioSize < 4u) {
        set_reason(reason, reasonSize, "Las tablas de audio/texto/modelos no contienen las entradas mínimas que consume el motor.");
        return 0;
    }

    /* audio.c reads thirteen offsets and subtracts [1..2], [4..5],
     * [5..6] and [6..7] before issuing DMA. Validate every source offset and
     * each span consumed by those expressions before the game can allocate. */
    {
        uint32_t audioTableStart = read_be32(data + id->assetLutStart + 39u * 4u);
        const uint8_t *audioTable = data + id->assetLutEnd + audioTableStart;
        for (item = 0u; item < DKR_AUDIO_TABLE_ENTRIES; item++) {
            uint32_t offset = read_be32(audioTable + item * 4u);
            if ((item != 0u && offset < previous) || offset > audioSize) {
                set_reason(reason, reasonSize, "La tabla de audio contiene un índice desordenado o fuera de ASSET_AUDIO.");
                return 0;
            }
            audioOffsets[item] = offset;
            previous = offset;
        }
    }
    if (audioOffsets[0] == 0u || audioOffsets[2] <= audioOffsets[1] ||
        audioOffsets[4] > audioSize - 4u || audioOffsets[5] <= audioOffsets[4] ||
        audioOffsets[6] <= audioOffsets[5] || audioOffsets[7] <= audioOffsets[6]) {
        set_reason(reason, reasonSize, "La tabla de audio no contiene los rangos no vacíos que audio.c solicita.");
        return 0;
    }

    if (!validate_text_and_model_indices(data, size, id, gameTextSize,
                                         gameTextTableSize, objectModelTableSize,
                                         objectModelsSize, reason, reasonSize)) return 0;
    set_reason(reason, reasonSize, "");
    return 1;
}

static int validate_asset_lut(const uint8_t *data, uint32_t size,
                              DkrRomId *id, char *reason, size_t reasonSize) {
    if (!dkr_rom_locate_lut(data, size, id, reason, reasonSize)) return 0;
    if (id->assetLutEnd != id->assetLutStart + DKR_ASSET_LUT_BYTES ||
        id->assetLutStart >= id->assetLutEnd || id->assetLutEnd > size ||
        id->romEnd == 0u || id->romEnd > size || id->validatedRomEnd > size) {
        set_reason(reason, reasonSize, "La LUT o ROM_END quedan fuera del archivo.");
        return 0;
    }
    return validate_required_asset_sections(data, size, id, reason, reasonSize);
}

DkrRomValidationOptions dkr_rom_validation_options_from_env(void) {
    DkrRomValidationOptions options;
    const char *anyRevision = getenv("MDKR_ROM_ANY_REVISION");
    const char *allowModified = getenv("MDKR_ROM_ALLOW_MODIFIED");
    options.allowAnyRevision = anyRevision != NULL && anyRevision[0] == '1';
    options.allowModified = allowModified != NULL && allowModified[0] == '1';
    return options;
}

const char *dkr_rom_reference_sha1(const char *build) {
    if (build != NULL && strcmp(build, "us.v77") == 0) {
        /* Official revision metadata: ver/verification/dkr.us.v77.sha1. */
        return "0cb115d8716dbbc2922fda38e533b9fe63bb9670";
    }
    return NULL;
}

const char *dkr_rom_reference_sha256(const char *build) {
    if (build != NULL && strcmp(build, "us.v80") == 0) {
        return "7de1a8fb2a9558cfc3d9ad4497df698c1e89cf7095ac1531557df2af40ba8bcf";
    }
    if (build != NULL && strcmp(build, "pal.v80") == 0) {
        return "584d59412b3a8c675f5569516a0406128028929e31544490a4dbc3ab16a038b9";
    }
    return NULL;
}

int dkr_rom_validate_image_for_build(uint8_t *data, uint32_t size,
                                     const char *displayName,
                                     const DkrRomValidationOptions *options,
                                     const char *expectedBuild,
                                     DkrRomValidation *out) {
    const DkrRomValidationOptions strict = {0, 0};
    const DkrRomValidationOptions *policy = options != NULL ? options : &strict;
    const char *name = displayName != NULL && displayName[0] != '\0'
                           ? displayName
                           : "Ese archivo";
    const char *order;
    const char *expectedSha256;
    const char *expectedSha1;
    char lutReason[256];

    if (out == NULL) {
        return 0;
    }
    memset(out, 0, sizeof(*out));
    out->code = DKR_ROM_VALIDATION_WRONG_SIZE;
    snprintf(out->byteOrder, sizeof(out->byteOrder), "%s", "???");

    if (data == NULL || size < 0x40u) {
        snprintf(out->message, sizeof(out->message),
                 "%s es demasiado pequeño para contener una cabecera ROM de Nintendo 64.", name);
        return 0;
    }
    if (size > DKR_ROM_MAX_SIZE_BYTES || (size & 3u) != 0u) {
        snprintf(out->message, sizeof(out->message),
                 "%s tiene un tamaño de cartucho no válido (%u bytes). La ROM debe "
                 "estar alineada a 4 bytes y no superar 64 MiB.", name, size);
        return 0;
    }
    if (!policy->allowModified && size != DKR_ROM_SIZE_BYTES) {
        snprintf(out->message, sizeof(out->message),
                 "%s ocupa %.2f MiB; la ROM base limpia debe medir exactamente 12 MiB "
                 "(12.582.912 bytes). Los tamaños variables solo se aceptan "
                 "para mods DKR administrados y validados estructuralmente.",
                 name, (double)size / (1024.0 * 1024.0));
        return 0;
    }

    order = dkr_rom_normalize_byte_order(data, size);
    if (order == NULL) {
        out->code = DKR_ROM_VALIDATION_WRONG_BYTE_ORDER;
        snprintf(out->message, sizeof(out->message),
                 "%s no contiene una firma de orden de bytes N64 .z64, .v64 o .n64 válida.", name);
        return 0;
    }
    snprintf(out->byteOrder, sizeof(out->byteOrder), "%s", order);

    dkr_rom_identify_for_build(data, expectedBuild, &out->id);
    if (out->id.verdict == DKR_ROM_UNKNOWN_REVISION && expectedBuild != NULL && expectedBuild[0] != '\0') {
        out->code = DKR_ROM_VALIDATION_BASE_MISMATCH;
        snprintf(out->message, sizeof(out->message),
                 "La revisión base declarada por el parche (%s) no coincide con el país/revisión de la cabecera DKR.",
                 expectedBuild);
        return 0;
    }
    if (out->id.verdict == DKR_ROM_NOT_DKR || out->id.decompBuild == NULL) {
        out->code = DKR_ROM_VALIDATION_UNSUPPORTED_REVISION;
        snprintf(out->message, sizeof(out->message),
                 "%s no se identifica como Diddy Kong Racing: título interno, formato de cartucho o cabecera no válidos.", name);
        return 0;
    }
    if (expectedBuild != NULL && expectedBuild[0] != '\0' &&
        (out->id.decompBuild == NULL || strcmp(out->id.decompBuild, expectedBuild) != 0)) {
        out->code = DKR_ROM_VALIDATION_BASE_MISMATCH;
        snprintf(out->message, sizeof(out->message),
                 "La revisión base declarada (%s) no coincide con la cabecera/CRC de la ROM (%s).",
                 expectedBuild, out->id.decompBuild != NULL ? out->id.decompBuild : "desconocida");
        return 0;
    }
    if (size < out->id.romEnd) {
        out->code = DKR_ROM_VALIDATION_WRONG_SIZE;
        snprintf(out->message, sizeof(out->message),
                 "%s está truncada para %s: hay %u bytes, pero se requieren al menos "
                 "%u bytes para contener los recursos mínimos de esa revisión.",
                 name, out->id.decompBuild, size, out->id.romEnd);
        return 0;
    }
    if (out->id.verdict != DKR_ROM_SUPPORTED && !policy->allowAnyRevision) {
        out->code = DKR_ROM_VALIDATION_UNSUPPORTED_REVISION;
        snprintf(out->message, sizeof(out->message),
                 "La ROM identifica Diddy Kong Racing (%s), pero esa región/revisión no está habilitada en este port. PAL 1.0 y Japón siguen rechazadas hasta validar idioma y guardados.",
                 out->id.decompBuild != NULL ? out->id.decompBuild : "revisión desconocida");
        return 0;
    }

    mdkr_sha256_hex(data, size, out->sha256);
    expectedSha256 = dkr_rom_reference_sha256(out->id.decompBuild);
    expectedSha1 = dkr_rom_reference_sha1(out->id.decompBuild);
    if (expectedSha1 != NULL) mdkr_sha1_hex(data, size, out->sha1);
    if (out->id.verdict == DKR_ROM_SUPPORTED && expectedSha256 != NULL &&
        strcmp(out->sha256, expectedSha256) != 0 && !policy->allowModified) {
        out->code = DKR_ROM_VALIDATION_HASH_MISMATCH;
        snprintf(out->message, sizeof(out->message),
                 "%s se identifica como %s, pero su SHA-256 completo no coincide "
                 "con la imagen de referencia. El volcado está modificado o dañado; "
                 "selecciona una copia limpia del cartucho.",
                 name, out->id.revisionName != NULL ? out->id.revisionName
                                                    : "a supported revision");
        return 0;
    }

    if (out->id.verdict == DKR_ROM_SUPPORTED && expectedSha1 != NULL &&
        strcmp(out->sha1, expectedSha1) != 0 && !policy->allowModified) {
        out->code = DKR_ROM_VALIDATION_HASH_MISMATCH;
        snprintf(out->message, sizeof(out->message),
                 "%s se identifica como %s, pero su SHA-1 completo no coincide "
                 "con la imagen US 1.0 de referencia. El volcado está modificado o "
                 "dañado; selecciona una copia limpia del cartucho.",
                 name, out->id.revisionName != NULL ? out->id.revisionName
                                                    : "US 1.0");
        return 0;
    }

    lutReason[0] = '\0';
    if (!validate_asset_lut(data, size, &out->id, lutReason, sizeof(lutReason))) {
        out->code = DKR_ROM_VALIDATION_INVALID_LAYOUT;
        snprintf(out->message, sizeof(out->message),
                 "%s: fallo de LUT/estructura para %s. %s",
                 name, out->id.decompBuild != NULL ? out->id.decompBuild : "la revisión base",
                 lutReason[0] != '\0' ? lutReason : "La tabla de recursos no es válida.");
        return 0;
    }

    out->code = DKR_ROM_VALIDATION_OK;
    dkr_rom_describe(&out->id, name, out->message, sizeof(out->message));
    if ((expectedSha256 != NULL && strcmp(out->sha256, expectedSha256) == 0) ||
        (expectedSha1 != NULL && strcmp(out->sha1, expectedSha1) == 0)) {
        size_t used = strlen(out->message);
        snprintf(out->message + used, sizeof(out->message) - used,
                 " Full-image integrity verified.");
    } else if (policy->allowModified) {
        size_t used = strlen(out->message);
        snprintf(out->message + used, sizeof(out->message) - used,
                 " Mod DKR administrado validado: imagen de %.2f MiB; los recursos "
                 "terminan en 0x%08X y todos los offsets de la LUT están dentro del archivo.",
                 (double)size / (1024.0 * 1024.0),
                 out->id.validatedRomEnd);
    }
    return 1;
}


int dkr_rom_validate_image(uint8_t *data, uint32_t size,
                           const char *displayName,
                           const DkrRomValidationOptions *options,
                           DkrRomValidation *out) {
    return dkr_rom_validate_image_for_build(data, size, displayName, options,
                                            NULL, out);
}
