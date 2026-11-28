#ifndef MDKR_SHA1_H
#define MDKR_SHA1_H

#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

#define MDKR_SHA1_DIGEST_SIZE 20
#define MDKR_SHA1_HEX_SIZE 41

typedef struct {
    uint32_t state[5];
    uint64_t totalBytes;
    uint8_t block[64];
    size_t blockSize;
} MdkrSha1;

void mdkr_sha1_init(MdkrSha1 *ctx);
void mdkr_sha1_update(MdkrSha1 *ctx, const void *data, size_t size);
void mdkr_sha1_final(MdkrSha1 *ctx, uint8_t digest[MDKR_SHA1_DIGEST_SIZE]);
void mdkr_sha1_hex(const void *data, size_t size, char hex[MDKR_SHA1_HEX_SIZE]);

#ifdef __cplusplus
}
#endif

#endif
