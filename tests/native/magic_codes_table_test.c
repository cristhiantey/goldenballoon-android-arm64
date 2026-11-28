#include <assert.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>

#include "asset_swap.h"

static void put_be16(uint8_t *dst, uint16_t value) {
    dst[0] = (uint8_t) (value >> 8);
    dst[1] = (uint8_t) value;
}

/* Build a small one-entry table in the on-disk big-endian representation. */
static size_t make_valid(uint8_t *blob, size_t capacity, uint32_t offsets_per_entry) {
    uint32_t index_bytes = (1u + offsets_per_entry) * 2u;
    uint32_t i;
    size_t size = index_bytes + offsets_per_entry * 2u;

    assert(offsets_per_entry == ASSET_MAGIC_CODES_V77_OFFSETS_PER_ENTRY ||
           offsets_per_entry == ASSET_MAGIC_CODES_V80_OFFSETS_PER_ENTRY);
    assert(size <= capacity);
    memset(blob, 0, capacity);
    put_be16(blob, 1);
    for (i = 0; i < offsets_per_entry; i++) {
        uint16_t offset = (uint16_t) (index_bytes + i * 2u);
        put_be16(blob + 2u + i * 2u, offset);
        blob[offset] = (uint8_t) ('A' + i);
        blob[offset + 1u] = '\0';
    }
    return size;
}

static void assert_unchanged_on_error_layout(uint8_t *blob, size_t size,
                                              uint32_t offsets_per_entry,
                                              AssetMagicCodesValidationError expected) {
    uint8_t before[1024];
    AssetMagicCodesValidation result;
    assert(size <= sizeof(before));
    memcpy(before, blob, size);
    assert(!asset_swap_misc_magic_codes_checked_layout(
        blob, (uint32_t) size, offsets_per_entry, &result));
    if (result.error != expected) {
        fprintf(stderr, "validation error mismatch: layout=%u expected=%d got=%d size=%zu\n",
                offsets_per_entry, (int) expected, (int) result.error, size);
    }
    assert(result.error == expected);
    assert(memcmp(before, blob, size) == 0);
}

static void test_valid_layout(uint32_t offsets_per_entry) {
    uint8_t blob[32];
    AssetMagicCodesValidation result;
    size_t size = make_valid(blob, sizeof(blob), offsets_per_entry);
    uint32_t expected_index_bytes = (1u + offsets_per_entry) * 2u;

    assert(asset_swap_misc_magic_codes_checked_layout(
        blob, (uint32_t) size, offsets_per_entry, &result));
    assert(result.error == ASSET_MAGIC_CODES_VALID);
    assert(result.resourceBytes == size);
    assert(result.entryCount == 1);
    assert(result.indexBlockBytes == expected_index_bytes);
    assert(result.firstStringOffset == expected_index_bytes);
    assert(blob[expected_index_bytes] == 'A' && blob[expected_index_bytes + 1u] == '\0');
    assert(strcmp(asset_magic_codes_validation_error_name(result.error), "valid") == 0);
#if !defined(__BYTE_ORDER__) || !defined(__ORDER_BIG_ENDIAN__) || \
    (__BYTE_ORDER__ != __ORDER_BIG_ENDIAN__)
    assert(blob[0] == 1 && blob[1] == 0); /* count is host little-endian */
    assert(blob[2] == (uint8_t) expected_index_bytes && blob[3] == 0);
#endif
}

static void test_compiled_profile_wrapper(void) {
    uint8_t blob[32];
    AssetMagicCodesValidation result;
    uint32_t profile_layout;
#if defined(VERSION_us_v77)
    profile_layout = ASSET_MAGIC_CODES_V77_OFFSETS_PER_ENTRY;
#else
    profile_layout = ASSET_MAGIC_CODES_V80_OFFSETS_PER_ENTRY;
#endif
    size_t size = make_valid(blob, sizeof(blob), profile_layout);
    assert(asset_swap_misc_magic_codes_checked(blob, (uint32_t) size, &result));
    assert(result.indexBlockBytes == (1u + profile_layout) * 2u);
}

static void test_null_and_short_buffer(uint32_t layout) {
    AssetMagicCodesValidation result;
    assert(!asset_swap_misc_magic_codes_checked_layout(NULL, 14, layout, &result));
    assert(result.error == ASSET_MAGIC_CODES_NULL_BUFFER);
    assert(result.resourceBytes == 14);
    {
        uint8_t byte = 0xA5;
        assert_unchanged_on_error_layout(&byte, 1, layout,
                                         ASSET_MAGIC_CODES_RESOURCE_TOO_SMALL);
    }
}

static void test_empty_table(uint32_t layout) {
    uint8_t blob[2] = {0, 0};
    assert_unchanged_on_error_layout(blob, sizeof(blob), layout,
                                     ASSET_MAGIC_CODES_EMPTY_TABLE);
}

static void test_index_block_bounds(uint32_t layout) {
    uint8_t blob[8] = {0};
    uint32_t expected_index_bytes = (1u + layout) * 2u;
    put_be16(blob, 1);
    assert_unchanged_on_error_layout(blob, expected_index_bytes - 1u, layout,
                                     ASSET_MAGIC_CODES_INDEX_BLOCK_OUT_OF_RANGE);
}

static void test_first_offset_mismatch(uint32_t layout) {
    uint8_t blob[32];
    AssetMagicCodesValidation result;
    size_t size = make_valid(blob, sizeof(blob), layout);
    uint16_t mismatch = (uint16_t) (((1u + layout) * 2u) - 1u);
    put_be16(blob + 2, mismatch);
    assert_unchanged_on_error_layout(blob, size, layout,
                                     ASSET_MAGIC_CODES_FIRST_OFFSET_MISMATCH);
    assert(!asset_swap_misc_magic_codes_checked_layout(
        blob, (uint32_t) size, layout, &result));
    assert(result.failingEntry == 0);
    assert(result.failingOffset == mismatch);
}

static void test_offset_before_payload(uint32_t layout) {
    uint8_t blob[32];
    AssetMagicCodesValidation result;
    size_t size = make_valid(blob, sizeof(blob), layout);
    uint16_t before_payload = (uint16_t) (((1u + layout) * 2u) - 2u);
    put_be16(blob + 4, before_payload);
    assert_unchanged_on_error_layout(blob, size, layout,
                                     ASSET_MAGIC_CODES_OFFSET_BEFORE_STRINGS);
    assert(!asset_swap_misc_magic_codes_checked_layout(
        blob, (uint32_t) size, layout, &result));
    assert(result.failingEntry == 1);
    assert(result.failingOffset == before_payload);
}

static void test_offset_outside_resource(uint32_t layout) {
    uint8_t blob[32];
    AssetMagicCodesValidation result;
    size_t size = make_valid(blob, sizeof(blob), layout);
    put_be16(blob + 4, (uint16_t) size);
    assert_unchanged_on_error_layout(blob, size, layout,
                                     ASSET_MAGIC_CODES_OFFSET_OUT_OF_RANGE);
    assert(!asset_swap_misc_magic_codes_checked_layout(
        blob, (uint32_t) size, layout, &result));
    assert(result.failingEntry == 1);
    assert(result.failingOffset == size);
}

static void test_missing_nul_terminator(uint32_t layout) {
    uint8_t blob[32];
    AssetMagicCodesValidation result;
    size_t size = make_valid(blob, sizeof(blob), layout);
    uint32_t first_string = (1u + layout) * 2u;
    memset(blob + first_string, 'X', size - first_string);
    assert_unchanged_on_error_layout(blob, size, layout,
                                     ASSET_MAGIC_CODES_STRING_NOT_TERMINATED);
    assert(!asset_swap_misc_magic_codes_checked_layout(
        blob, (uint32_t) size, layout, &result));
    assert(result.failingEntry == 0);
    assert(result.failingOffset == first_string);
}

/* Reproduction of the user's v77 trace: 29 entries, 960-byte resource,
 * and first string offset 118 == (1 + 29*2)*2. This is valid v77 format,
 * not the 176-byte index block assumed by the v80-only validator. */
static void test_v77_real_shape_29_entries(void) {
    uint8_t blob[960];
    AssetMagicCodesValidation result;
    uint32_t i;
    memset(blob, 0, sizeof(blob));
    put_be16(blob, 29);
    put_be16(blob + 2, 118);
    for (i = 1; i < 29u * 2u; i++) {
        put_be16(blob + 2u + i * 2u, 118);
    }
    blob[118] = '\0';
    assert(asset_swap_misc_magic_codes_checked_layout(
        blob, sizeof(blob), ASSET_MAGIC_CODES_V77_OFFSETS_PER_ENTRY, &result));
    assert(result.entryCount == 29);
    assert(result.indexBlockBytes == 118);
    assert(result.firstStringOffset == 118);
    assert(result.resourceBytes == 960);
}

static void test_unsupported_layout(void) {
    uint8_t blob[8] = {0, 1, 0, 4, 0, 6, 0, 0};
    uint8_t before[sizeof(blob)];
    AssetMagicCodesValidation result;
    memcpy(before, blob, sizeof(blob));
    assert(!asset_swap_misc_magic_codes_checked_layout(blob, sizeof(blob), 1, &result));
    assert(result.error == ASSET_MAGIC_CODES_UNSUPPORTED_INDEX_LAYOUT);
    assert(memcmp(before, blob, sizeof(blob)) == 0);
    assert(strcmp(asset_magic_codes_validation_error_name(result.error),
                  "unsupported-index-layout") == 0);
}

int main(void) {
    const uint32_t layouts[] = {
        ASSET_MAGIC_CODES_V77_OFFSETS_PER_ENTRY,
        ASSET_MAGIC_CODES_V80_OFFSETS_PER_ENTRY
    };
    size_t i;
    test_valid_layout(ASSET_MAGIC_CODES_V77_OFFSETS_PER_ENTRY);
    test_valid_layout(ASSET_MAGIC_CODES_V80_OFFSETS_PER_ENTRY);
    test_compiled_profile_wrapper();
    test_v77_real_shape_29_entries();
    test_unsupported_layout();
    for (i = 0; i < sizeof(layouts) / sizeof(layouts[0]); i++) {
        uint32_t layout = layouts[i];
        test_null_and_short_buffer(layout);
        test_empty_table(layout);
        test_index_block_bounds(layout);
        test_first_offset_mismatch(layout);
        test_offset_before_payload(layout);
        test_offset_outside_resource(layout);
        test_missing_nul_terminator(layout);
    }
#if defined(VERSION_us_v77)
    puts("magic_codes_table_test: PASS (both layouts, wrapper=v77)");
#else
    puts("magic_codes_table_test: PASS (both layouts, wrapper=v80)");
#endif
    return 0;
}
