package com.itamadersomajinc.mycloud.core.native

import android.util.Log

/**
 * Kotlin surface of the reused TeleVault C++ core.
 *
 * Everything below is implemented in `app/src/main/cpp` on top of the original
 * desktop sources (`src/crypto`, `src/chunker`, `src/compress`). The bridge is
 * stateless, allocation-safe and thread-safe: calls may come from any coroutine
 * dispatcher.
 */
object NativeCore {

    private const val TAG = "NativeCore"

    /** True when `libtelevaultcore.so` loaded successfully on this device. */
    @Volatile
    var isLoaded: Boolean = false
        private set

    /** Last load failure, surfaced in Settings → Diagnostics. */
    @Volatile
    var loadError: String? = null
        private set

    init {
        try {
            System.loadLibrary("televaultcore")
            isLoaded = true
        } catch (t: Throwable) {
            isLoaded = false
            loadError = t.message ?: t.javaClass.simpleName
            Log.e(TAG, "Unable to load native core", t)
        }
    }

    fun requireLoaded() {
        check(isLoaded) { "Native core unavailable: ${loadError ?: "unknown error"}" }
    }

    external fun nativeInit(workDir: String)
    external fun nativeInfo(): String
    external fun nativeSelfTest(): String

    external fun nativeBlake3File(path: String): String
    external fun nativeBlake3Bytes(data: ByteArray): String

    external fun nativeDeriveKeyScrypt(
        password: String,
        salt: ByteArray,
        logN: Int,
        r: Int,
        p: Int
    ): ByteArray

    external fun nativeDeriveKeyPbkdf2(password: String, salt: ByteArray, iterations: Int): ByteArray

    external fun nativeEncryptChunk(key: ByteArray, data: ByteArray): ByteArray
    external fun nativeDecryptChunk(key: ByteArray, data: ByteArray): ByteArray

    external fun nativeCompressZstd(data: ByteArray, level: Int): ByteArray
    external fun nativeDecompressZstd(data: ByteArray): ByteArray

    /**
     * Streams `[offset, offset + length)` of [srcPath] through zstd (optional)
     * and AES-256-GCM, writing the ciphertext chunk to [outPath].
     * Returns a JSON object: cipherHash, plainHash, plainSize, cipherSize, compressed.
     */
    external fun nativeSealChunk(
        key: ByteArray,
        srcPath: String,
        offset: Long,
        length: Long,
        outPath: String,
        compress: Boolean,
        level: Int,
        encrypt: Boolean
    ): String

    /**
     * Decrypts + verifies one chunk and writes the plaintext at [destOffset]
     * inside [destPath]. Compression is auto-detected from the zstd frame
     * magic. Returns JSON: plainHash, plainSize, verified, compressed.
     */
    external fun nativeOpenChunk(
        key: ByteArray,
        cipherPath: String,
        expectedPlainHash: String,
        destPath: String,
        destOffset: Long,
        encrypted: Boolean
    ): String

    external fun nativeOpenChunkBytes(
        key: ByteArray,
        cipherPath: String,
        expectedPlainHash: String,
        encrypted: Boolean
    ): ByteArray

    external fun nativeCountChunks(fileSize: Long, chunkSize: Int): Int
}
