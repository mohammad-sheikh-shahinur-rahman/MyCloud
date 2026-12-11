#pragma once

// TeleVault Android — native pipeline that glues the reused desktop core
// (BLAKE3 hashing, zstd compression, AES-256-GCM chunk sealing) into
// Android-friendly, file-oriented operations.

#include <cstdint>
#include <string>
#include <vector>

namespace tv::android {

struct SealResult {
    std::string cipher_hash;   // BLAKE3(ciphertext chunk) — ChunkInfo::hash
    std::string plain_hash;    // BLAKE3(plaintext chunk)  — ChunkInfo::original_hash
    uint64_t plain_size{0};
    uint64_t cipher_size{0};
    bool compressed{false};
};

struct OpenResult {
    std::string plain_hash;
    uint64_t plain_size{0};
    bool verified{false};
    bool compressed{false};
};

/// Reads [offset, offset+length) of `src_path`, optionally compresses it with
/// zstd, optionally encrypts it with AES-256-GCM (same 44-byte wire format as
/// desktop), writes it to `out_path` and returns both BLAKE3 digests.
/// `plain_hash` is always the digest of the *original*, uncompressed bytes.
/// When `encrypt` is false the (possibly compressed) payload is stored as-is;
/// this is the explicit, user-opted no-client-side-encryption mode.
SealResult seal_chunk_file(const std::vector<uint8_t>& key,
                           const std::string& src_path,
                           uint64_t offset,
                           uint64_t length,
                           const std::string& out_path,
                           bool compress,
                           int compression_level,
                           bool encrypt);

/// Decrypts (when `encrypted`) one chunk and appends the plaintext at
/// `dest_offset` inside `dest_path` (created on demand). Compression is detected
/// from the zstd frame magic, so the caller never has to persist a compressed
/// flag. Throws when the AES-GCM tag or the plaintext BLAKE3 digest does not
/// match.
OpenResult open_chunk_to_file(const std::vector<uint8_t>& key,
                              const std::string& cipher_path,
                              const std::string& expected_plain_hash,
                              const std::string& dest_path,
                              uint64_t dest_offset,
                              bool encrypted);

/// Same as above but returns the plaintext in memory.
std::vector<uint8_t> open_chunk_to_bytes(const std::vector<uint8_t>& key,
                                         const std::string& cipher_path,
                                         const std::string& expected_plain_hash,
                                         OpenResult* info,
                                         bool encrypted);

}  // namespace tv::android
