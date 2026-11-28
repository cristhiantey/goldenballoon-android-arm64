#include "sha1.h"

#include <string.h>

static uint32_t rotate_left(uint32_t value, unsigned count) {
    return (value << count) | (value >> (32u - count));
}

static uint32_t read_be32(const uint8_t *bytes) {
    return ((uint32_t)bytes[0] << 24) | ((uint32_t)bytes[1] << 16) |
           ((uint32_t)bytes[2] << 8) | (uint32_t)bytes[3];
}

static void write_be32(uint8_t *bytes, uint32_t value) {
    bytes[0] = (uint8_t)(value >> 24);
    bytes[1] = (uint8_t)(value >> 16);
    bytes[2] = (uint8_t)(value >> 8);
    bytes[3] = (uint8_t)value;
}

static void transform(MdkrSha1 *ctx, const uint8_t block[64]) {
    uint32_t words[80];
    uint32_t a, b, c, d, e;
    unsigned i;

    for (i = 0; i < 16; i++) words[i] = read_be32(block + i * 4u);
    for (; i < 80; i++) {
        words[i] = rotate_left(words[i - 3] ^ words[i - 8] ^
                               words[i - 14] ^ words[i - 16], 1);
    }

    a = ctx->state[0];
    b = ctx->state[1];
    c = ctx->state[2];
    d = ctx->state[3];
    e = ctx->state[4];
    for (i = 0; i < 80; i++) {
        uint32_t f, k, temp;
        if (i < 20) {
            f = (b & c) | ((~b) & d);
            k = 0x5a827999u;
        } else if (i < 40) {
            f = b ^ c ^ d;
            k = 0x6ed9eba1u;
        } else if (i < 60) {
            f = (b & c) | (b & d) | (c & d);
            k = 0x8f1bbcdcu;
        } else {
            f = b ^ c ^ d;
            k = 0xca62c1d6u;
        }
        temp = rotate_left(a, 5) + f + e + k + words[i];
        e = d;
        d = c;
        c = rotate_left(b, 30);
        b = a;
        a = temp;
    }
    ctx->state[0] += a;
    ctx->state[1] += b;
    ctx->state[2] += c;
    ctx->state[3] += d;
    ctx->state[4] += e;
}

void mdkr_sha1_init(MdkrSha1 *ctx) {
    static const uint32_t initialState[5] = {
        0x67452301u, 0xefcdab89u, 0x98badcfeu, 0x10325476u, 0xc3d2e1f0u
    };
    memcpy(ctx->state, initialState, sizeof(initialState));
    ctx->totalBytes = 0;
    ctx->blockSize = 0;
}

void mdkr_sha1_update(MdkrSha1 *ctx, const void *data, size_t size) {
    const uint8_t *bytes = (const uint8_t *)data;
    ctx->totalBytes += size;
    while (size > 0) {
        size_t available = sizeof(ctx->block) - ctx->blockSize;
        size_t take = size < available ? size : available;
        memcpy(ctx->block + ctx->blockSize, bytes, take);
        ctx->blockSize += take;
        bytes += take;
        size -= take;
        if (ctx->blockSize == sizeof(ctx->block)) {
            transform(ctx, ctx->block);
            ctx->blockSize = 0;
        }
    }
}

void mdkr_sha1_final(MdkrSha1 *ctx, uint8_t digest[MDKR_SHA1_DIGEST_SIZE]) {
    uint64_t totalBits = ctx->totalBytes * 8u;
    unsigned i;

    ctx->block[ctx->blockSize++] = 0x80;
    if (ctx->blockSize > 56) {
        memset(ctx->block + ctx->blockSize, 0, sizeof(ctx->block) - ctx->blockSize);
        transform(ctx, ctx->block);
        ctx->blockSize = 0;
    }
    memset(ctx->block + ctx->blockSize, 0, 56 - ctx->blockSize);
    for (i = 0; i < 8; i++) ctx->block[63 - i] = (uint8_t)(totalBits >> (i * 8u));
    transform(ctx, ctx->block);
    for (i = 0; i < 5; i++) write_be32(digest + i * 4u, ctx->state[i]);
    memset(ctx, 0, sizeof(*ctx));
}

void mdkr_sha1_hex(const void *data, size_t size, char hex[MDKR_SHA1_HEX_SIZE]) {
    static const char digits[] = "0123456789abcdef";
    MdkrSha1 ctx;
    uint8_t digest[MDKR_SHA1_DIGEST_SIZE];
    unsigned i;

    mdkr_sha1_init(&ctx);
    mdkr_sha1_update(&ctx, data, size);
    mdkr_sha1_final(&ctx, digest);
    for (i = 0; i < MDKR_SHA1_DIGEST_SIZE; i++) {
        hex[i * 2u] = digits[digest[i] >> 4];
        hex[i * 2u + 1u] = digits[digest[i] & 0x0fu];
    }
    hex[MDKR_SHA1_HEX_SIZE - 1] = '\0';
}
