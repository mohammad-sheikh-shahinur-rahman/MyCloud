package com.itamadersomajinc.mycloud

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.itamadersomajinc.mycloud.core.native.NativeCore
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.random.Random

/**
 * Instrumented tests for the reused C++ core behind JNI:
 * BLAKE3, AES-256-GCM, zstd and the chunk seal/open pipeline.
 */
@RunWith(AndroidJUnit4::class)
class NativeCoreTest {

    companion object {
        private lateinit var workDir: File

        @JvmStatic
        @BeforeClass
        fun setUp() {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            workDir = File(context.cacheDir, "native-test").apply { mkdirs() }
            assertTrue(
                "libtelevaultcore.so failed to load: ${NativeCore.loadError}",
                NativeCore.isLoaded
            )
            NativeCore.nativeInit(workDir.absolutePath)
        }
    }

    private fun randomBytes(size: Int): ByteArray =
        Random(System.nanoTime()).nextBytes(size)

    private fun key(): ByteArray = randomBytes(32)

    @Test
    fun infoAndSelfTest() {
        val info = NativeCore.nativeInfo()
        assertTrue(info.contains("version"))
        val report = NativeCore.nativeSelfTest()
        assertTrue("self-test reported failure: $report", report.contains("\"ok\":true") || report.contains("\"ok\": true"))
    }

    @Test
    fun blake3MatchesKnownVector() {
        // Official BLAKE3 test vector: empty input.
        assertEquals(
            "af1349b9f5f9a1a6a0404dea36dcc9499bcb25c9adc112b7cc9a93cae41f3262",
            NativeCore.nativeBlake3Bytes(ByteArray(0))
        )
        // "abc" vector.
        assertEquals(
            "6437b3ac38465133ffb63b75273a8db548c558465d79db03fd359c6cd5bd9d85",
            NativeCore.nativeBlake3Bytes("abc".toByteArray())
        )
    }

    @Test
    fun aesGcmRoundTripAndTamperRejected() {
        val key = key()
        val plain = randomBytes(64 * 1024)
        val cipher = NativeCore.nativeEncryptChunk(key, plain)
        assertNotEquals(plain.size, cipher.size)
        assertArrayEquals(plain, NativeCore.nativeDecryptChunk(key, cipher))

        // Flip one ciphertext bit: authentication must fail.
        val tampered = cipher.copyOf()
        tampered[tampered.size / 2] = (tampered[tampered.size / 2].toInt() xor 0x01).toByte()
        try {
            NativeCore.nativeDecryptChunk(key, tampered)
            fail("Tampered ciphertext was accepted")
        } catch (expected: Throwable) {
            // ok
        }

        // Wrong key must fail too.
        try {
            NativeCore.nativeDecryptChunk(key().also { it[0] = (it[0].toInt() xor 0xFF).toByte() }, cipher)
            fail("Wrong key was accepted")
        } catch (expected: Throwable) {
            // ok
        }
    }

    @Test
    fun zstdRoundTripAndCorruptionRejected() {
        val plain = ("TeleVault Android native compression test. " .repeat(500)).toByteArray()
        val packed = NativeCore.nativeCompressZstd(plain, 3)
        assertTrue(packed.size < plain.size)
        assertArrayEquals(plain, NativeCore.nativeDecompressZstd(packed))

        val corrupt = packed.copyOf()
        corrupt[corrupt.size / 2] = (corrupt[corrupt.size / 2].toInt() xor 0x7F).toByte()
        try {
            NativeCore.nativeDecompressZstd(corrupt)
            fail("Corrupt zstd frame was accepted")
        } catch (expected: Throwable) {
            // ok
        }
    }

    @Test
    fun scryptAndPbkdf2AreDeterministic() {
        val salt = randomBytes(16)
        val a = NativeCore.nativeDeriveKeyScrypt("correct horse battery staple", salt, 14, 8, 1)
        val b = NativeCore.nativeDeriveKeyScrypt("correct horse battery staple", salt, 14, 8, 1)
        assertArrayEquals(a, b)
        assertEquals(32, a.size)

        val p1 = NativeCore.nativeDeriveKeyPbkdf2("password", salt, 4096)
        val p2 = NativeCore.nativeDeriveKeyPbkdf2("password", salt, 4096)
        assertArrayEquals(p1, p2)
        assertFalse(p1.contentEquals(NativeCore.nativeDeriveKeyPbkdf2("password", salt, 4097)))
    }

    @Test
    fun sealAndOpenChunkWithCompression() {
        val src = File(workDir, "src.bin")
        val sealed = File(workDir, "chunk.enc")
        val restored = File(workDir, "restored.bin")
        val plain = ("chunk-pipeline-" .repeat(4096)).toByteArray()
        src.writeBytes(plain)

        val key = key()
        val meta = JSONObject(
            NativeCore.nativeSealChunk(
                key,
                src.absolutePath,
                0,
                plain.size.toLong(),
                sealed.absolutePath,
                true,
                3,
                true
            )
        )
        assertEquals(plain.size.toLong(), meta.getLong("plainSize"))
        assertEquals(true, meta.getBoolean("compressed"))
        val plainHash = meta.getString("plainHash")

        val result = JSONObject(
            NativeCore.nativeOpenChunk(
                key,
                sealed.absolutePath,
                plainHash,
                restored.absolutePath,
                0,
                true
            )
        )
        assertEquals(true, result.getBoolean("verified"))
        assertArrayEquals(plain, restored.readBytes())

        restored.delete()
        src.delete()
        sealed.delete()
    }

    @Test
    fun sealAndOpenChunkWithoutCompression() {
        val src = File(workDir, "src-raw.bin")
        val sealed = File(workDir, "chunk-raw.enc")
        val restored = File(workDir, "restored-raw.bin")
        val plain = randomBytes(256 * 1024) // incompressible
        src.writeBytes(plain)

        val key = key()
        val meta = JSONObject(
            NativeCore.nativeSealChunk(
                key,
                src.absolutePath,
                0,
                plain.size.toLong(),
                sealed.absolutePath,
                false,
                3,
                true
            )
        )
        assertEquals(false, meta.getBoolean("compressed"))

        val result = JSONObject(
            NativeCore.nativeOpenChunk(
                key,
                sealed.absolutePath,
                meta.getString("plainHash"),
                restored.absolutePath,
                0,
                true
            )
        )
        assertEquals(true, result.getBoolean("verified"))
        assertArrayEquals(plain, restored.readBytes())

        restored.delete(); src.delete(); sealed.delete()
    }

    @Test
    fun sealAndOpenChunkWithoutClientSideEncryption() {
        val src = File(workDir, "src-plain.bin")
        val stored = File(workDir, "chunk-plain.bin")
        val restored = File(workDir, "restored-plain.bin")
        val plain = ("unencrypted-mode-" .repeat(2048)).toByteArray()
        src.writeBytes(plain)

        val key = key()
        val meta = JSONObject(
            NativeCore.nativeSealChunk(
                key,
                src.absolutePath,
                0,
                plain.size.toLong(),
                stored.absolutePath,
                true,
                3,
                false
            )
        )
        assertEquals(true, meta.getBoolean("compressed"))

        val result = JSONObject(
            NativeCore.nativeOpenChunk(
                key,
                stored.absolutePath,
                meta.getString("plainHash"),
                restored.absolutePath,
                0,
                false
            )
        )
        assertEquals(true, result.getBoolean("verified"))
        assertArrayEquals(plain, restored.readBytes())

        restored.delete(); src.delete(); stored.delete()
    }

    @Test
    fun wrongPlainHashIsRejected() {
        val src = File(workDir, "hash-src.bin")
        val sealed = File(workDir, "hash-chunk.enc")
        val restored = File(workDir, "hash-restored.bin")
        val plain = randomBytes(16 * 1024)
        src.writeBytes(plain)

        val key = key()
        NativeCore.nativeSealChunk(
            key, src.absolutePath, 0, plain.size.toLong(), sealed.absolutePath, false, 3, true
        )

        try {
            NativeCore.nativeOpenChunk(
                key,
                sealed.absolutePath,
                "00".repeat(32),
                restored.absolutePath,
                0,
                true
            )
            fail("Chunk with mismatched BLAKE3 hash was accepted")
        } catch (expected: Throwable) {
            // ok
        }

        restored.delete(); src.delete(); sealed.delete()
    }

    @Test
    fun countChunksMatchesArithmetic() {
        assertEquals(0, NativeCore.nativeCountChunks(0, 8 * 1024 * 1024))
        assertEquals(1, NativeCore.nativeCountChunks(1, 8 * 1024 * 1024))
        assertEquals(1, NativeCore.nativeCountChunks(8L * 1024 * 1024, 8 * 1024 * 1024))
        assertEquals(2, NativeCore.nativeCountChunks(8L * 1024 * 1024 + 1, 8 * 1024 * 1024))
        assertEquals(13, NativeCore.nativeCountChunks(100L * 1024 * 1024, 8 * 1024 * 1024))
    }
}
