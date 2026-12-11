package com.itamadersomajinc.mycloud.core.crypto

import android.content.Context
import android.util.Base64
import java.security.SecureRandom

/**
 * Owns the 32-byte AES-256 vault key and the TDLib database key.
 *
 * Both are generated with [SecureRandom] once per install and stored only in
 * Keystore-wrapped form. There is no password to log, and no plaintext key ever
 * touches a preference file, a log line or a crash report.
 */
class VaultKeys(context: Context) {

    private val prefs = context.getSharedPreferences("televault.keys", Context.MODE_PRIVATE)
    private val keystore = KeystoreManager()

    /** 32-byte key used for AES-256-GCM chunk encryption. */
    fun vaultKey(): ByteArray = synchronized(LOCK) {
        val stored = prefs.getString(KEY_VAULT, null) ?: return@synchronized create(KEY_VAULT)
        runCatching { keystore.open(Base64.decode(stored, Base64.NO_WRAP)) }
            .getOrElse { create(KEY_VAULT) }
    }

    /** 32-byte key handed to TDLib for its local database encryption. */
    fun databaseKey(): ByteArray = synchronized(LOCK) {
        val stored = prefs.getString(KEY_DB, null) ?: return@synchronized create(KEY_DB)
        runCatching { keystore.open(Base64.decode(stored, Base64.NO_WRAP)) }
            .getOrElse { create(KEY_DB) }
    }

    /** Wipes key material (logout / "reset vault"). */
    fun destroy() = synchronized(LOCK) {
        prefs.edit().clear().apply()
    }

    private fun create(slot: String): ByteArray {
        val key = ByteArray(KEY_SIZE)
        SecureRandom().nextBytes(key)
        val sealed = Base64.encodeToString(keystore.seal(key), Base64.NO_WRAP)
        prefs.edit().putString(slot, sealed).apply()
        return key
    }

    private companion object {
        const val KEY_SIZE = 32
        const val KEY_VAULT = "vault_key_v1"
        const val KEY_DB = "tdlib_db_key_v1"
        val LOCK = Any()
    }
}
