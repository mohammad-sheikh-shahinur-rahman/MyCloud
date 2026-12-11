// TeleVault Android Edition — Kotlin ⇄ C++ JNI bridge.
//
// The bridge is deliberately thin: it exposes the reused TeleVault core
// (AES-256-GCM, scrypt/PBKDF2, BLAKE3, Zstandard, chunking) as safe, coarse
// grained primitives. All Telegram I/O, UI state and persistence live in
// Kotlin; all cryptography, hashing and compression stay in the native core.
//
// Error policy: every entry point catches all C++ exceptions and rethrows a
// Java exception. No partial writes are left behind for sealed chunks because
// the ciphertext file is written in one shot.

#include <jni.h>

#include <android/log.h>

#include <algorithm>
#include <cstdint>
#include <cstring>
#include <limits>
#include <memory>
#include <mutex>
#include <span>
#include <stdexcept>
#include <string>
#include <vector>

#include <nlohmann/json.hpp>
#include <openssl/opensslv.h>
#include <spdlog/spdlog.h>
#include <zstd.h>

#include "chunker/chunker.hpp"
#include "chunker/hash.hpp"
#include "compress/zstd.hpp"
#include "crypto/aes256gcm.hpp"
#include "crypto/kdf.hpp"
#include "pipeline.hpp"

#define TV_LOG_TAG "TeleVaultNative"
#define TV_LOGI(...) __android_log_print(ANDROID_LOG_INFO, TV_LOG_TAG, __VA_ARGS__)
#define TV_LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TV_LOG_TAG, __VA_ARGS__)

namespace {

using nlohmann::json;

void throw_java(JNIEnv* env, const char* cls, const std::string& message) {
    if (env->ExceptionCheck()) {
        return;
    }
    jclass c = env->FindClass(cls);
    if (c == nullptr) {
        env->ExceptionClear();
        c = env->FindClass("java/lang/RuntimeException");
        if (c == nullptr) return;
    }
    env->ThrowNew(c, message.c_str());
}

template <typename Fn>
auto guarded(JNIEnv* env, Fn&& fn, decltype(fn()) fallback) -> decltype(fn()) {
    try {
        return fn();
    } catch (const std::bad_alloc&) {
        throw_java(env, "java/lang/OutOfMemoryError", "native allocation failed");
    } catch (const std::invalid_argument& e) {
        throw_java(env, "java/lang/IllegalArgumentException", e.what());
    } catch (const std::exception& e) {
        throw_java(env, "java/lang/IllegalStateException", e.what());
    } catch (...) {
        throw_java(env, "java/lang/IllegalStateException", "unknown native failure");
    }
    return fallback;
}

template <typename Fn>
void guarded_void(JNIEnv* env, Fn&& fn) {
    try {
        fn();
    } catch (const std::bad_alloc&) {
        throw_java(env, "java/lang/OutOfMemoryError", "native allocation failed");
    } catch (const std::invalid_argument& e) {
        throw_java(env, "java/lang/IllegalArgumentException", e.what());
    } catch (const std::exception& e) {
        throw_java(env, "java/lang/IllegalStateException", e.what());
    } catch (...) {
        throw_java(env, "java/lang/IllegalStateException", "unknown native failure");
    }
}

std::string from_jstring(JNIEnv* env, jstring value) {
    if (value == nullptr) return {};
    const char* raw = env->GetStringUTFChars(value, nullptr);
    if (raw == nullptr) {
        throw std::runtime_error("Failed to read Java string");
    }
    std::string out(raw);
    env->ReleaseStringUTFChars(value, raw);
    return out;
}

jstring to_jstring(JNIEnv* env, const std::string& value) {
    return env->NewStringUTF(value.c_str());
}

std::vector<uint8_t> from_jbytes(JNIEnv* env, jbyteArray array) {
    if (array == nullptr) return {};
    jsize len = env->GetArrayLength(array);
    std::vector<uint8_t> out(static_cast<size_t>(len));
    if (len > 0) {
        env->GetByteArrayRegion(array, 0, len, reinterpret_cast<jbyte*>(out.data()));
    }
    return out;
}

jbyteArray to_jbytes(JNIEnv* env, std::span<const uint8_t> data) {
    if (data.size() > static_cast<size_t>(std::numeric_limits<jsize>::max())) {
        throw std::runtime_error("Native buffer too large for a single Java array");
    }
    jbyteArray out = env->NewByteArray(static_cast<jsize>(data.size()));
    if (out == nullptr) {
        throw std::bad_alloc();
    }
    if (!data.empty()) {
        env->SetByteArrayRegion(out, 0, static_cast<jsize>(data.size()),
                                reinterpret_cast<const jbyte*>(data.data()));
    }
    return out;
}

void require_key(const std::vector<uint8_t>& key) {
    if (key.size() != tv::KEY_SIZE) {
        throw std::invalid_argument("AES-256 key must be exactly 32 bytes");
    }
}

std::string openssl_version_string() {
    return std::string(OPENSSL_VERSION_TEXT);
}

// One-time native initialization: silence spdlog's default stdout logger
// (Android has no usable stdout) and keep a sink-less default logger so the
// reused core's debug calls stay allocation-free no-ops.
void ensure_logging() {
    static std::once_flag once;
    std::call_once(once, [] {
        auto logger = std::make_shared<spdlog::logger>("televault");
        spdlog::set_default_logger(logger);
        spdlog::set_level(spdlog::level::off);
        TV_LOGI("native core initialised: BLAKE3 + zstd %s + %s",
                ZSTD_versionString(), OPENSSL_VERSION_TEXT);
    });
}

struct RuntimeInfo {
    std::string work_dir;
};

RuntimeInfo& runtime() {
    static RuntimeInfo info;
    return info;
}

}  // namespace

extern "C" {

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM*, void*) {
    ensure_logging();
    return JNI_VERSION_1_6;
}

JNIEXPORT void JNICALL
Java_com_itamadersomajinc_mycloud_core_native_NativeCore_nativeInit(JNIEnv* env, jobject,
                                                                     jstring workDir) {
    guarded_void(env, [&] {
        ensure_logging();
        runtime().work_dir = from_jstring(env, workDir);
        TV_LOGI("work dir: %s", runtime().work_dir.c_str());
    });
}

JNIEXPORT jstring JNICALL
Java_com_itamadersomajinc_mycloud_core_native_NativeCore_nativeInfo(JNIEnv* env, jobject) {
    return guarded(
        env,
        [&]() -> jstring {
            json info = {
                {"core", "televault"},
                {"version", std::string(TELEVAULT_VERSION)},
                {"abi", std::string(TV_ABI)},
                {"blake3", true},
                {"zstd", ZSTD_versionString()},
                {"zstdVersion", static_cast<int>(ZSTD_versionNumber())},
                {"openssl", openssl_version_string()},
                {"aesGcm", true},
                {"scrypt", true},
                {"pbkdf2", true},
                {"workDir", runtime().work_dir},
            };
            return to_jstring(env, info.dump());
        },
        nullptr);
}

JNIEXPORT jstring JNICALL
Java_com_itamadersomajinc_mycloud_core_native_NativeCore_nativeSelfTest(JNIEnv* env, jobject) {
    return guarded(
        env,
        [&]() -> jstring {
            ensure_logging();
            json out;
            out["blake3"] = false;
            out["aesGcm"] = false;
            out["zstd"] = false;
            out["kdf"] = false;

            // BLAKE3 known-answer test (official vector for "abc").
            const std::string abc = "abc";
            auto digest = tv::hash_data(
                std::span<const uint8_t>(reinterpret_cast<const uint8_t*>(abc.data()), abc.size()),
                64);
            out["blake3Digest"] = digest;
            out["blake3"] = digest ==
                "6437b3ac38465133ffb63b75273a8db548c558465d79db03fd359c6cd5bd9d85";

            // AES-256-GCM round trip with a deterministic key.
            std::vector<uint8_t> key(tv::KEY_SIZE, 0x42);
            std::vector<uint8_t> plain = {0, 1, 2, 3, 0xFE, 0xFF, 0x7F, 0x80};
            auto cipher = tv::encrypt_chunk(
                std::span<const uint8_t>(plain.data(), plain.size()),
                std::span<const uint8_t>(key.data(), key.size()));
            out["aesWireOverhead"] = static_cast<int>(cipher.size() - plain.size());
            auto back = tv::decrypt_chunk(
                std::span<const uint8_t>(cipher.data(), cipher.size()),
                std::span<const uint8_t>(key.data(), key.size()));
            out["aesGcm"] = back == plain;

            // zstd round trip.
            std::string big(64 * 1024, 'A');
            std::vector<uint8_t> big_bytes(big.begin(), big.end());
            auto packed = tv::compress_data(
                std::span<const uint8_t>(big_bytes.data(), big_bytes.size()), 3);
            auto unpacked = tv::decompress_data_tolerant(
                std::span<const uint8_t>(packed.data(), packed.size()), true);
            out["zstdRatio"] = big_bytes.empty()
                ? 0.0
                : static_cast<double>(packed.size()) / static_cast<double>(big_bytes.size());
            out["zstd"] = unpacked == big_bytes;

            // scrypt KDF (desktop-compatible parameters are heavy; the bridge
            // verifies the primitive with light parameters).
            std::vector<uint8_t> salt = {1, 2, 3, 4, 5, 6, 7, 8};
            auto k1 = tv::derive_key_scrypt("televault", salt, 1024, 1, 1);
            auto k2 = tv::derive_key_scrypt("televault", salt, 1024, 1, 1);
            out["kdf"] = k1 == k2 && k1.size() == 32;

            out["ok"] = out["blake3"].get<bool>() && out["aesGcm"].get<bool>() &&
                        out["zstd"].get<bool>() && out["kdf"].get<bool>();
            return to_jstring(env, out.dump());
        },
        nullptr);
}

JNIEXPORT jstring JNICALL
Java_com_itamadersomajinc_mycloud_core_native_NativeCore_nativeBlake3File(JNIEnv* env, jobject,
                                                                           jstring path) {
    return guarded(
        env,
        [&]() -> jstring {
            auto p = from_jstring(env, path);
            auto hex = tv::hash_file(p, 64);
            return to_jstring(env, hex);
        },
        nullptr);
}

JNIEXPORT jstring JNICALL
Java_com_itamadersomajinc_mycloud_core_native_NativeCore_nativeBlake3Bytes(JNIEnv* env, jobject,
                                                                            jbyteArray data) {
    return guarded(
        env,
        [&]() -> jstring {
            auto bytes = from_jbytes(env, data);
            auto hex = tv::hash_data(
                std::span<const uint8_t>(bytes.data(), bytes.size()), 64);
            return to_jstring(env, hex);
        },
        nullptr);
}

JNIEXPORT jbyteArray JNICALL
Java_com_itamadersomajinc_mycloud_core_native_NativeCore_nativeDeriveKeyScrypt(
    JNIEnv* env, jobject, jstring password, jbyteArray salt, jint log_n, jint r, jint p) {
    return guarded(
        env,
        [&]() -> jbyteArray {
            auto pass = from_jstring(env, password);
            auto salt_bytes = from_jbytes(env, salt);
            uint64_t n = uint64_t{1} << static_cast<uint32_t>(std::max(1, static_cast<int>(log_n)));
            auto key = tv::derive_key_scrypt(pass, salt_bytes, n,
                                             static_cast<uint32_t>(std::max(1, static_cast<int>(r))),
                                             static_cast<uint32_t>(std::max(1, static_cast<int>(p))));
            return to_jbytes(env, std::span<const uint8_t>(key.data(), key.size()));
        },
        nullptr);
}

JNIEXPORT jbyteArray JNICALL
Java_com_itamadersomajinc_mycloud_core_native_NativeCore_nativeDeriveKeyPbkdf2(
    JNIEnv* env, jobject, jstring password, jbyteArray salt, jint iterations) {
    return guarded(
        env,
        [&]() -> jbyteArray {
            auto pass = from_jstring(env, password);
            auto salt_bytes = from_jbytes(env, salt);
            auto key = tv::derive_key_pbkdf2(pass, salt_bytes,
                                             static_cast<uint32_t>(std::max(1, static_cast<int>(iterations))));
            return to_jbytes(env, std::span<const uint8_t>(key.data(), key.size()));
        },
        nullptr);
}

JNIEXPORT jbyteArray JNICALL
Java_com_itamadersomajinc_mycloud_core_native_NativeCore_nativeEncryptChunk(
    JNIEnv* env, jobject, jbyteArray key, jbyteArray data) {
    return guarded(
        env,
        [&]() -> jbyteArray {
            auto k = from_jbytes(env, key);
            require_key(k);
            auto plain = from_jbytes(env, data);
            auto cipher = tv::encrypt_chunk(
                std::span<const uint8_t>(plain.data(), plain.size()),
                std::span<const uint8_t>(k.data(), k.size()));
            return to_jbytes(env, std::span<const uint8_t>(cipher.data(), cipher.size()));
        },
        nullptr);
}

JNIEXPORT jbyteArray JNICALL
Java_com_itamadersomajinc_mycloud_core_native_NativeCore_nativeDecryptChunk(
    JNIEnv* env, jobject, jbyteArray key, jbyteArray data) {
    return guarded(
        env,
        [&]() -> jbyteArray {
            auto k = from_jbytes(env, key);
            require_key(k);
            auto cipher = from_jbytes(env, data);
            auto plain = tv::decrypt_chunk(
                std::span<const uint8_t>(cipher.data(), cipher.size()),
                std::span<const uint8_t>(k.data(), k.size()));
            return to_jbytes(env, std::span<const uint8_t>(plain.data(), plain.size()));
        },
        nullptr);
}

JNIEXPORT jbyteArray JNICALL
Java_com_itamadersomajinc_mycloud_core_native_NativeCore_nativeCompressZstd(
    JNIEnv* env, jobject, jbyteArray data, jint level) {
    return guarded(
        env,
        [&]() -> jbyteArray {
            auto in = from_jbytes(env, data);
            auto out = tv::compress_data(std::span<const uint8_t>(in.data(), in.size()),
                                         static_cast<int>(level));
            return to_jbytes(env, std::span<const uint8_t>(out.data(), out.size()));
        },
        nullptr);
}

JNIEXPORT jbyteArray JNICALL
Java_com_itamadersomajinc_mycloud_core_native_NativeCore_nativeDecompressZstd(
    JNIEnv* env, jobject, jbyteArray data) {
    return guarded(
        env,
        [&]() -> jbyteArray {
            auto in = from_jbytes(env, data);
            auto out = tv::decompress_data(std::span<const uint8_t>(in.data(), in.size()));
            return to_jbytes(env, std::span<const uint8_t>(out.data(), out.size()));
        },
        nullptr);
}

JNIEXPORT jstring JNICALL
Java_com_itamadersomajinc_mycloud_core_native_NativeCore_nativeSealChunk(
    JNIEnv* env, jobject, jbyteArray key, jstring srcPath, jlong offset, jlong length,
    jstring outPath, jboolean compress, jint level, jboolean encrypt) {
    return guarded(
        env,
        [&]() -> jstring {
            auto k = from_jbytes(env, key);
            auto src = from_jstring(env, srcPath);
            auto dst = from_jstring(env, outPath);
            auto result = tv::android::seal_chunk_file(
                k, src, static_cast<uint64_t>(offset), static_cast<uint64_t>(length), dst,
                compress == JNI_TRUE, static_cast<int>(level), encrypt == JNI_TRUE);
            json out = {
                {"cipherHash", result.cipher_hash},
                {"plainHash", result.plain_hash},
                {"plainSize", result.plain_size},
                {"cipherSize", result.cipher_size},
                {"compressed", result.compressed},
            };
            return to_jstring(env, out.dump());
        },
        nullptr);
}

JNIEXPORT jstring JNICALL
Java_com_itamadersomajinc_mycloud_core_native_NativeCore_nativeOpenChunk(
    JNIEnv* env, jobject, jbyteArray key, jstring cipherPath,
    jstring expectedPlainHash, jstring destPath, jlong destOffset, jboolean encrypted) {
    return guarded(
        env,
        [&]() -> jstring {
            auto k = from_jbytes(env, key);
            auto result = tv::android::open_chunk_to_file(
                k, from_jstring(env, cipherPath),
                from_jstring(env, expectedPlainHash), from_jstring(env, destPath),
                static_cast<uint64_t>(destOffset), encrypted == JNI_TRUE);
            json out = {
                {"plainHash", result.plain_hash},
                {"plainSize", result.plain_size},
                {"verified", result.verified},
                {"compressed", result.compressed},
            };
            return to_jstring(env, out.dump());
        },
        nullptr);
}

JNIEXPORT jbyteArray JNICALL
Java_com_itamadersomajinc_mycloud_core_native_NativeCore_nativeOpenChunkBytes(
    JNIEnv* env, jobject, jbyteArray key, jstring cipherPath,
    jstring expectedPlainHash, jboolean encrypted) {
    return guarded(
        env,
        [&]() -> jbyteArray {
            auto k = from_jbytes(env, key);
            auto out = tv::android::open_chunk_to_bytes(
                k, from_jstring(env, cipherPath),
                from_jstring(env, expectedPlainHash), nullptr, encrypted == JNI_TRUE);
            return to_jbytes(env, std::span<const uint8_t>(out.data(), out.size()));
        },
        nullptr);
}

JNIEXPORT jint JNICALL
Java_com_itamadersomajinc_mycloud_core_native_NativeCore_nativeCountChunks(
    JNIEnv* env, jobject, jlong fileSize, jint chunkSize) {
    return guarded(
        env,
        [&]() -> jint {
            if (fileSize < 0 || chunkSize <= 0) {
                throw std::invalid_argument("fileSize must be >= 0 and chunkSize > 0");
            }
            return static_cast<jint>(tv::count_chunks(
                static_cast<uint64_t>(fileSize), static_cast<uint64_t>(chunkSize)));
        },
        -1);
}

}  // extern "C"
