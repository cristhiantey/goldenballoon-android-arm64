# Android consumes the same game/platform source list as desktop. Keep the
# supported list explicit: the game data model remains portable, while the
# Android packaging layer decides whether to emit one ABI or a multi-ABI APK.
set(MDKR_ANDROID_SUPPORTED_ABIS arm64-v8a armeabi-v7a)
if(NOT ANDROID_ABI IN_LIST MDKR_ANDROID_SUPPORTED_ABIS)
    message(FATAL_ERROR
        "Unsupported Android ABI '${ANDROID_ABI}'. Supported: arm64-v8a, armeabi-v7a.")
endif()
if(ANDROID_ABI STREQUAL "armeabi-v7a")
    add_compile_definitions(MDKR_ANDROID_ARMV7=1 bcmp=memcmp)
    # NEON and -O3 for project and dependencies, independent of NDK defaults. Every
    # armeabi-v7a device able to run the minSdk (Android 8) has NEON; the previous
    # scalar VFP baseline left the SIMD unit unused on Cortex-A53 cores.
    add_compile_options(-mfpu=neon -O3)
    set(SDL_ARMNEON ON CACHE BOOL "" FORCE)
else()
    add_compile_definitions(MDKR_ANDROID_ARM64=1 bcmp=memcmp)
endif()
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set(BUILD_TESTING OFF CACHE BOOL "" FORCE)
set(MDKR_APP OFF CACHE BOOL "" FORCE)
set(MDKR_WEBGPU_BACKEND OFF CACHE BOOL "" FORCE)
set(MDKR_CHARACTER_KTX2 OFF CACHE BOOL "" FORCE)
set(MDKR_CHARACTER_LOD_TOOLS OFF CACHE BOOL "" FORCE)
set(MDKR_NATIVE_PHONE_PARTY OFF CACHE BOOL "" FORCE)
set(MDKR_ENABLE_ONLINE_BETA ON CACHE BOOL "" FORCE)
set(MDKR_ENABLE_ONLINE_ROOM_PREVIEW OFF CACHE BOOL "" FORCE)
set(SDL_SHARED ON CACHE BOOL "" FORCE)
set(SDL_STATIC OFF CACHE BOOL "" FORCE)
set(SDL_TEST OFF CACHE BOOL "" FORCE)
set(SDL_TESTS OFF CACHE BOOL "" FORCE)
set(SDL2_DIR "${CMAKE_SOURCE_DIR}/third_party/SDL2" CACHE PATH "SDL2 sources")
if(NOT EXISTS "${SDL2_DIR}/CMakeLists.txt")
    message(FATAL_ERROR "Run python3 tools/android/build.py --prepare first (SDL2 missing).")
endif()
add_subdirectory("${SDL2_DIR}" "${CMAKE_BINARY_DIR}/sdl2")
set(SDL2_INCLUDE_DIRS "${SDL2_DIR}/include")
set(SDL2_LIBRARIES SDL2)

if(EXISTS "${CMAKE_SOURCE_DIR}/third_party/archives")
    set(ENV{MDKR_CHARACTER_TEXT_DEP_CACHE} "${CMAKE_SOURCE_DIR}/third_party/archives")
endif()
