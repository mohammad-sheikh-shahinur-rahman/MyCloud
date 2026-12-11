cmake_minimum_required(VERSION 3.22)

# TeleVault Android Edition — native core for the NDK.
# Reuses the portable parts of the original desktop C++ core verbatim.
project(televault_android_core LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 23)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)
set(CMAKE_C_STANDARD 11)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

get_filename_component(TV_REPO_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/../../../../.." ABSOLUTE)
set(TV_SRC "${TV_REPO_ROOT}/src")
set(TP "${CMAKE_CURRENT_SOURCE_DIR}/third_party")

message(STATUS "TeleVault core: repo root = ${TV_REPO_ROOT}")
message(STATUS "TeleVault core: ABI = ${ANDROID_ABI}, api = ${ANDROID_PLATFORM_LEVEL}")

# ─────────────────────────────────────────────────────────────────────────────
# Zstandard 1.5.7 (vendored, portable C)
# ─────────────────────────────────────────────────────────────────────────────
file(GLOB TV_ZSTD_SOURCES
    "${TP}/zstd/common/*.c"
    "${TP}/zstd/compress/*.c"
    "${TP}/zstd/decompress/*.c"
)
add_library(tv_zstd STATIC ${TV_ZSTD_SOURCES})
target_include_directories(tv_zstd PUBLIC "${TP}/zstd")
target_compile_definitions(tv_zstd PRIVATE ZSTD_DISABLE_ASM ZSTD_MULTITHREAD=0)
target_compile_options(tv_zstd PRIVATE -O3 -fvisibility=hidden)

# ─────────────────────────────────────────────────────────────────────────────
# BLAKE3 1.5.4 (vendored; portable backend keeps every ABI deterministic)
# ─────────────────────────────────────────────────────────────────────────────
add_library(tv_blake3 STATIC
    "${TP}/blake3/blake3.c"
    "${TP}/blake3/blake3_dispatch.c"
    "${TP}/blake3/blake3_portable.c"
)
target_include_directories(tv_blake3 PUBLIC "${TP}/blake3")
target_compile_definitions(tv_blake3 PRIVATE
    BLAKE3_NO_SSE2=1 BLAKE3_NO_SSE41=1 BLAKE3_NO_AVX2=1
    BLAKE3_NO_AVX512=1 BLAKE3_NO_NEON=1 BLAKE3_USE_NEON=0
)
target_compile_options(tv_blake3 PRIVATE -O3 -fvisibility=hidden)

# ─────────────────────────────────────────────────────────────────────────────
# OpenSSL 3 static build for Android (stage via tools/build-openssl-android.sh)
# ─────────────────────────────────────────────────────────────────────────────
set(TV_OPENSSL_DIR "${TP}/openssl/${ANDROID_ABI}")
if(NOT EXISTS "${TV_OPENSSL_DIR}/lib/libcrypto.a")
    message(FATAL_ERROR
        "Static OpenSSL for ${ANDROID_ABI} not found in ${TV_OPENSSL_DIR}. "
        "Run tools/build-openssl-android.sh (or the WSL cross-build) first.")
endif()
add_library(tv_crypto STATIC IMPORTED)
set_target_properties(tv_crypto PROPERTIES
    IMPORTED_LOCATION "${TV_OPENSSL_DIR}/lib/libcrypto.a"
    INTERFACE_INCLUDE_DIRECTORIES "${TV_OPENSSL_DIR}/include")

# ─────────────────────────────────────────────────────────────────────────────
# Reused original TeleVault core sources (unmodified)
# ─────────────────────────────────────────────────────────────────────────────
set(TV_REUSED_SOURCES
    "${TV_SRC}/crypto/aes256gcm.cpp"
    "${TV_SRC}/crypto/kdf.cpp"
    "${TV_SRC}/crypto/stream.cpp"
    "${TV_SRC}/chunker/chunker.cpp"
    "${TV_SRC}/chunker/fastcdc.cpp"
    "${TV_SRC}/chunker/hash.cpp"
    "${TV_SRC}/chunker/writer.cpp"
    "${TV_SRC}/compress/zstd.cpp"
    "${TV_SRC}/compress/stream.cpp"
)

add_library(televaultcore SHARED
    ${TV_REUSED_SOURCES}
    "${CMAKE_CURRENT_SOURCE_DIR}/pipeline.cpp"
    "${CMAKE_CURRENT_SOURCE_DIR}/televault_jni.cpp"
)

target_include_directories(televaultcore PRIVATE
    "${TV_SRC}"
    "${TP}/spdlog"
    "${TP}"
)

target_compile_definitions(televaultcore PRIVATE
    SPDLOG_HEADER_ONLY=1
    TELEVAULT_VERSION="4.0.3-android.1"
    TV_ABI="${ANDROID_ABI}"
    TV_ANDROID=1
)

target_compile_options(televaultcore PRIVATE
    -fexceptions -frtti -fvisibility=hidden -O2
    -ffunction-sections -fdata-sections
)

target_link_libraries(televaultcore
    tv_zstd
    tv_blake3
    tv_crypto
    android
    log
    z
)

# libcrypto needs the Android libdl/log hooks and pulls in pthreads implicitly.
find_library(TV_LIBDL dl)
if(TV_LIBDL)
    target_link_libraries(televaultcore ${TV_LIBDL})
endif()
target_link_options(televaultcore PRIVATE
    -Wl,--gc-sections
    -Wl,-z,max-page-size=16384
)
