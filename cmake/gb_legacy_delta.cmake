# Build the decoder used by DKR-R's legacy patch importer. Sources are pinned to
# an upstream revision and every downloaded source is SHA-256 checked by CMake.
# No DeltaPatcher GUI/wxWidgets code is pulled into the Android game.
include(FetchContent)
set(_gb_xdelta_rev ff322e592383227b0d65ddfde7e0e5bbc504dc15) # xdelta3 v3.2.0
set(_gb_xdelta_dir "${CMAKE_BINARY_DIR}/_deps/gb-xdelta-3.2.0")
file(MAKE_DIRECTORY "${_gb_xdelta_dir}")
function(gb_xdelta_file name digest)
    set(path "${_gb_xdelta_dir}/${name}")
    if(EXISTS "${path}")
        file(SHA256 "${path}" actual)
        string(TOLOWER "${digest}" digest)
        if(actual STREQUAL digest)
            return()
        endif()
    endif()
    file(DOWNLOAD
        "https://raw.githubusercontent.com/jmacd/xdelta/${_gb_xdelta_rev}/xdelta3/${name}"
        "${path}" TLS_VERIFY ON STATUS download_status)
    list(GET download_status 0 download_code)
    if(NOT download_code EQUAL 0 OR NOT EXISTS "${path}")
        file(REMOVE "${path}")
        message(FATAL_ERROR "Could not fetch pinned xdelta source ${name}: ${download_status}. Configure with network access, or provide the exact pinned file in ${_gb_xdelta_dir}.")
    endif()
    file(SHA256 "${path}" actual)
    string(TOLOWER "${digest}" digest)
    if(NOT actual STREQUAL digest)
        file(REMOVE "${path}")
        message(FATAL_ERROR "SHA-256 mismatch for pinned xdelta source ${name}; the file was discarded.")
    endif()
endfunction()
gb_xdelta_file(xdelta3.c 7859a6c730de096f9d3a342d43de33df2d1ea7119e179d938a75aba8a52ea9ab)
gb_xdelta_file(xdelta3.h 72371206cc4b7ee5a9c7f52c56e1eb92d204756db433a718caae2062097382f2)
gb_xdelta_file(xdelta3-internal.h f6069453f85268923a63b0af2d539c8e6780b92bd8116fac0cc7ac1853709a12)
gb_xdelta_file(xdelta3-list.h b42f583b58ae35bec6540abc4559a9b512ed9780cb07e866644e542e532bac77)
gb_xdelta_file(xdelta3-hash.h 4c7cdd63911920af0b4eb6f4991ef72644eb5fc38c1a00ac51ae31385da830c8)
gb_xdelta_file(xdelta3-cfgs.h 195986fd77604e48731d6c9df49ef1e4aa2e069522a57af9ac3b3b337e226214)
gb_xdelta_file(xdelta3-decode.h a004e307019a64a72516545c4795ab7c0443db00b52fae8e64c9e02924f43eaa)
gb_xdelta_file(xdelta3-second.h 54f29bb83094aaadadca79cea16b88aa2a1ca9a2f4926f1696effa59458e6df8)
gb_xdelta_file(xdelta3-fgk.h eaa5461cb0593b2b2a8124f39ba1d9ded989b72f45b44f57a9838484bff8aacb)
gb_xdelta_file(xdelta3-djw.h aad88a9e1c3dfeedc7b02dfdc496fd2836b4e653a1f79e4408987f45c5257f22)
gb_xdelta_file(xdelta3-lzma.h 19bdc41f3f635afda6278b1e2981931cb9af3167ffd1f58125095418e91221b2)

function(gb_delta_lzma)
    set(BUILD_SHARED_LIBS OFF)
    set(BUILD_TESTING OFF)
    set(XZ_NLS OFF)
    set(XZ_TOOL_XZ OFF)
    set(XZ_TOOL_XZDEC OFF)
    set(XZ_TOOL_LZMADEC OFF)
    set(XZ_TOOL_LZMAINFO OFF)
    set(XZ_TOOL_SCRIPTS OFF)
    set(XZ_TOOL_SYMLINKS OFF)
    set(XZ_DOC OFF)
    # DOWNLOAD_EXTRACT_TIMESTAMP was added in CMake 3.24. Older CMake (e.g. 3.22,
    # the version bundled with the Android SDK) swallows the unknown keyword into
    # URL_HASH and fails with a misleading "malformed hash" error.
    set(_gb_delta_xz_extract_args "")
    if(CMAKE_VERSION VERSION_GREATER_EQUAL 3.24)
        set(_gb_delta_xz_extract_args DOWNLOAD_EXTRACT_TIMESTAMP TRUE)
    endif()
    FetchContent_Declare(gb_delta_xz
        URL https://codeload.github.com/tukaani-project/xz/tar.gz/refs/tags/v5.8.1
        URL_HASH SHA256=bdbc23fbf9098843357e71e49685724fda2c320c29cb1b25fd90505f14bb0b3d
        ${_gb_delta_xz_extract_args})
    FetchContent_MakeAvailable(gb_delta_xz)
    set(_gb_delta_lzma_api "${gb_delta_xz_SOURCE_DIR}/src/liblzma/api" PARENT_SCOPE)
endfunction()
gb_delta_lzma()

add_library(GoldenBalloonXDelta STATIC "${_gb_xdelta_dir}/xdelta3.c"
    "${CMAKE_SOURCE_DIR}/platform/android/legacy_delta_lzma_boundary.c")
set_property(SOURCE "${_gb_xdelta_dir}/xdelta3.c" APPEND PROPERTY
    COMPILE_DEFINITIONS lzma_stream_decoder=dkr_mods_lzma_stream_decoder)
set(_gb_size_t "${CMAKE_SIZEOF_VOID_P}")
target_include_directories(GoldenBalloonXDelta PUBLIC "${_gb_xdelta_dir}" PRIVATE "${_gb_delta_lzma_api}")
target_compile_definitions(GoldenBalloonXDelta PUBLIC
    SIZEOF_SIZE_T=${_gb_size_t} SIZEOF_UNSIGNED_LONG_LONG=8
    XD3_ENCODER=0 XD3_MAIN=0 SECONDARY_LZMA=1 SECONDARY_DJW=1 SECONDARY_FGK=1
    HAVE_LZMA_H=1 XD3_HARDMAXWINSIZE=67108864 NOMINMAX)
target_compile_definitions(GoldenBalloonXDelta PRIVATE LZMA_API_STATIC)
if(NOT MSVC)
    # xdelta3-fgk.h calls encoder-only helpers (xd3_encode_bit/xd3_flush_bits) from a
    # function that is only referenced when XD3_ENCODER=1. Newer clang (NDK r28)
    # rejects the implicit declaration. The function is static and unreferenced in
    # this decoder-only build, so the compiler discards it.
    target_compile_options(GoldenBalloonXDelta PRIVATE -Wno-implicit-function-declaration)
endif()
if(TARGET liblzma)
    target_link_libraries(GoldenBalloonXDelta PUBLIC liblzma)
elseif(TARGET lzma)
    target_link_libraries(GoldenBalloonXDelta PUBLIC lzma)
else()
    message(FATAL_ERROR "Pinned XDelta needs liblzma from XZ 5.8.1, but the target is missing.")
endif()
