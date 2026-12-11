#include "pipeline.hpp"

#include <algorithm>
#include <cstring>
#include <filesystem>
#include <fstream>
#include <limits>
#include <stdexcept>

#include "chunker/hash.hpp"
#include "compress/zstd.hpp"
#include "crypto/aes256gcm.hpp"

namespace tv::android {
namespace {

std::vector<uint8_t> read_range(const std::string& path, uint64_t offset, uint64_t length) {
    std::ifstream in(path, std::ios::binary);
    if (!in) {
        throw std::runtime_error("Cannot open source file: " + path);
    }
    in.seekg(static_cast<std::streamoff>(offset), std::ios::beg);
    if (!in) {
        throw std::runtime_error("Invalid seek offset for: " + path);
    }
    if (length > static_cast<uint64_t>(std::numeric_limits<size_t>::max())) {
        throw std::runtime_error("Chunk too large to buffer");
    }
    std::vector<uint8_t> buf(static_cast<size_t>(length));
    if (length > 0) {
        in.read(reinterpret_cast<char*>(buf.data()), static_cast<std::streamsize>(length));
        auto got = static_cast<uint64_t>(in.gcount());
        if (got != length) {
            throw std::runtime_error("Short read: expected " + std::to_string(length) +
                                     " bytes, got " + std::to_string(got));
        }
    }
    return buf;
}

void write_range(const std::string& path, uint64_t offset, std::span<const uint8_t> data) {
    namespace fs = std::filesystem;
    std::error_code ec;
    if (!fs::exists(path, ec)) {
        std::ofstream create(path, std::ios::binary | std::ios::trunc);
        if (!create) {
            throw std::runtime_error("Cannot create destination file: " + path);
        }
    }
    std::fstream out(path, std::ios::binary | std::ios::in | std::ios::out);
    if (!out) {
        throw std::runtime_error("Cannot open destination file: " + path);
    }
    out.seekp(static_cast<std::streamoff>(offset), std::ios::beg);
    if (!out) {
        throw std::runtime_error("Invalid destination offset for: " + path);
    }
    if (!data.empty()) {
        out.write(reinterpret_cast<const char*>(data.data()),
                  static_cast<std::streamsize>(data.size()));
    }
    out.flush();
    if (!out) {
        throw std::runtime_error("Write failed for: " + path);
    }
}

std::vector<uint8_t> read_whole(const std::string& path) {
    std::ifstream in(path, std::ios::binary);
    if (!in) {
        throw std::runtime_error("Cannot open ciphertext chunk: " + path);
    }
    return std::vector<uint8_t>((std::istreambuf_iterator<char>(in)),
                                std::istreambuf_iterator<char>());
}

}  // namespace

SealResult seal_chunk_file(const std::vector<uint8_t>& key,
                           const std::string& src_path,
                           uint64_t offset,
                           uint64_t length,
                           const std::string& out_path,
                           bool compress,
                           int compression_level,
                           bool encrypt) {
    if (encrypt && key.size() != tv::KEY_SIZE) {
        throw std::runtime_error("AES-256 key must be 32 bytes");
    }

    auto plain = read_range(src_path, offset, length);

    SealResult result;
    result.plain_size = plain.size();
    result.plain_hash = tv::hash_data(plain, 64);

    std::vector<uint8_t> payload = plain;
    if (compress && !plain.empty()) {
        auto compressed = tv::compress_data(plain, compression_level);
        // Only keep the compressed form when it actually helps (matches desktop
        // behavior for incompressible media payloads).
        if (!compressed.empty() && compressed.size() < plain.size()) {
            payload = std::move(compressed);
            result.compressed = true;
        }
    }

    std::vector<uint8_t> stored;
    if (encrypt) {
        stored = tv::encrypt_chunk(std::span<const uint8_t>(payload.data(), payload.size()),
                                   std::span<const uint8_t>(key.data(), key.size()));
    } else {
        stored = payload;
    }
    result.cipher_size = stored.size();
    result.cipher_hash = tv::hash_data(stored, 64);

    std::ofstream out(out_path, std::ios::binary | std::ios::trunc);
    if (!out) {
        throw std::runtime_error("Cannot write ciphertext chunk: " + out_path);
    }
    if (!stored.empty()) {
        out.write(reinterpret_cast<const char*>(stored.data()),
                  static_cast<std::streamsize>(stored.size()));
    }
    out.flush();
    if (!out) {
        throw std::runtime_error("Ciphertext write failed: " + out_path);
    }
    return result;
}

OpenResult open_chunk_to_file(const std::vector<uint8_t>& key,
                              const std::string& cipher_path,
                              const std::string& expected_plain_hash,
                              const std::string& dest_path,
                              uint64_t dest_offset,
                              bool encrypted) {
    if (encrypted && key.size() != tv::KEY_SIZE) {
        throw std::runtime_error("AES-256 key must be 32 bytes");
    }

    auto cipher = read_whole(cipher_path);
    std::vector<uint8_t> payload;
    if (encrypted) {
        if (cipher.size() < tv::LEGACY_OVERHEAD) {
            throw std::runtime_error("Ciphertext chunk truncated: " + cipher_path);
        }
        payload = tv::decrypt_chunk(std::span<const uint8_t>(cipher.data(), cipher.size()),
                                    std::span<const uint8_t>(key.data(), key.size()));
    } else {
        payload = std::move(cipher);
    }

    OpenResult result;
    result.compressed = tv::is_zstd_frame(std::span<const uint8_t>(payload.data(), payload.size()));
    auto plain = std::move(payload);
    if (result.compressed) {
        plain = tv::decompress_data(std::span<const uint8_t>(plain.data(), plain.size()));
    }

    result.plain_hash = tv::hash_data(plain, 64);
    if (!expected_plain_hash.empty() && !tv::hash_matches(result.plain_hash, expected_plain_hash)) {
        throw std::runtime_error("BLAKE3 mismatch after decryption (plaintext integrity failure)");
    }
    result.plain_size = plain.size();
    result.verified = true;

    write_range(dest_path, dest_offset, plain);
    return result;
}

std::vector<uint8_t> open_chunk_to_bytes(const std::vector<uint8_t>& key,
                                        const std::string& cipher_path,
                                        const std::string& expected_plain_hash,
                                        OpenResult* info,
                                        bool encrypted) {
    if (encrypted && key.size() != tv::KEY_SIZE) {
        throw std::runtime_error("AES-256 key must be 32 bytes");
    }
    auto cipher = read_whole(cipher_path);
    std::vector<uint8_t> payload;
    if (encrypted) {
        if (cipher.size() < tv::LEGACY_OVERHEAD) {
            throw std::runtime_error("Ciphertext chunk truncated: " + cipher_path);
        }
        payload = tv::decrypt_chunk(std::span<const uint8_t>(cipher.data(), cipher.size()),
                                    std::span<const uint8_t>(key.data(), key.size()));
    } else {
        payload = std::move(cipher);
    }

    bool compressed = tv::is_zstd_frame(std::span<const uint8_t>(payload.data(), payload.size()));
    if (compressed) {
        payload = tv::decompress_data(std::span<const uint8_t>(payload.data(), payload.size()));
    }

    if (!expected_plain_hash.empty()) {
        auto digest = tv::hash_data(payload, 64);
        if (!tv::hash_matches(digest, expected_plain_hash)) {
            throw std::runtime_error("BLAKE3 mismatch after decryption (plaintext integrity failure)");
        }
        if (info != nullptr) {
            info->plain_hash = digest;
        }
    }
    if (info != nullptr) {
        info->plain_size = payload.size();
        info->verified = true;
        info->compressed = compressed;
    }
    return payload;
}

}  // namespace tv::android
