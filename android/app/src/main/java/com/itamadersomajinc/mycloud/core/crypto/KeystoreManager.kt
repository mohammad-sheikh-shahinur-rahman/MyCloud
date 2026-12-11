package com.itamadersomajinc.mycloud.core.crypto

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Android Keystore–backed wrapping key.
 *
 * The material never leaves the TEE/StrongBox when the device provides one.
 * It protects the TeleVault data key (and the TDLib database key) at rest, so a
 * filesystem copy of the app sandbox is useless without this device.
 */
class KeystoreManager(private val keyAlias: String = DEFAULT_ALIAS) {

    private val keyStore: KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    private fun masterKey(): SecretKey {
        (keyStore.getEntry(keyAlias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey().also { generated ->
            // Some OEM keystores need an explicit import round trip; re-read.
            (keyStore.getEntry(keyAlias, null) as? KeyStore.SecretKeyEntry)?.secretKey ?: generated
        }
    }

    fun seal(plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, masterKey())
        val iv = cipher.iv
        val body = cipher.doFinal(plaintext)
        return ByteArray(1 + iv.size + body.size).also { out ->
            out[0] = VERSION
            System.arraycopy(iv, 0, out, 1, iv.size)
            System.arraycopy(body, 0, out, 1 + iv.size, body.size)
        }
    }

    fun open(sealed: ByteArray): ByteArray {
        require(sealed.size > 1 + IV_SIZE) { "Sealed blob is truncated" }
        require(sealed[0] == VERSION) { "Unsupported sealed blob version ${sealed[0]}" }
        val iv = sealed.copyOfRange(1, 1 + IV_SIZE)
        val body = sealed.copyOfRange(1 + IV_SIZE, sealed.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, masterKey(), GCMParameterSpec(TAG_BITS, iv))
        return cipher.doFinal(body)
    }

    fun sealString(value: String): String =
        Base64.encodeToString(seal(value.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)

    fun openString(value: String): String =
        String(open(Base64.decode(value, Base64.NO_WRAP)), Charsets.UTF_8)

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val DEFAULT_ALIAS = "televault.master.v1"
        private const val VERSION: Byte = 1
        private const val IV_SIZE = 12
        private const val TAG_BITS = 128
    }
}
