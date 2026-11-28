#include <assert.h>
#include <string.h>

#include "sha1.h"

int main(void) {
    char hex[MDKR_SHA1_HEX_SIZE];
    mdkr_sha1_hex("", 0, hex);
    assert(strcmp(hex, "da39a3ee5e6b4b0d3255bfef95601890afd80709") == 0);
    mdkr_sha1_hex("abc", 3, hex);
    assert(strcmp(hex, "a9993e364706816aba3e25717850c26c9cd0d89d") == 0);
    mdkr_sha1_hex("The quick brown fox jumps over the lazy dog", 43, hex);
    assert(strcmp(hex, "2fd4e1c67a2d28fced849ee1bb76e7391b93eb12") == 0);
    return 0;
}
