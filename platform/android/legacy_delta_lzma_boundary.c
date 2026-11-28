#include <lzma.h>
#include <stdint.h>
/* Bound secondary LZMA dictionary allocation for hostile patch streams. */
lzma_ret dkr_mods_lzma_stream_decoder(lzma_stream *stream, uint64_t limit, uint32_t flags) {
    const uint64_t maximum = UINT64_C(67108864);
    return lzma_stream_decoder(stream, limit < maximum ? limit : maximum, flags);
}
