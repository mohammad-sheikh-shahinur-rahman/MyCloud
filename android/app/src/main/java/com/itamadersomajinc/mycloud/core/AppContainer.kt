package com.itamadersomajinc.mycloud.core

import android.content.Context
import androidx.work.WorkManager
import com.itamadersomajinc.mycloud.core.ai.AiIndexer
import com.itamadersomajinc.mycloud.core.crypto.VaultKeys
import com.itamadersomajinc.mycloud.core.data.db.TeleVaultDatabase
import com.itamadersomajinc.mycloud.core.data.media.MediaStoreRepository
import com.itamadersomajinc.mycloud.core.data.prefs.SettingsRepository
import com.itamadersomajinc.mycloud.core.data.vault.FileStaging
import com.itamadersomajinc.mycloud.core.data.vault.VaultRepository
import com.itamadersomajinc.mycloud.core.telegram.TdLibGateway

/**
 * Manual dependency graph (no hidden DI framework, no reflection).
 *
 * Heavy objects (TDLib client, ML models) are created lazily so app start stays
 * fast and a failure in one subsystem (e.g. native core) surfaces explicitly in
 * Settings → Diagnostics instead of crashing the launcher.
 */
class AppContainer(context: Context) {

    val appContext: Context = context.applicationContext

    val database: TeleVaultDatabase by lazy { TeleVaultDatabase.build(appContext) }

    val settings: SettingsRepository by lazy { SettingsRepository(appContext) }

    val keys: VaultKeys by lazy { VaultKeys(appContext) }

    val mediaStore: MediaStoreRepository by lazy { MediaStoreRepository(appContext) }

    val staging: FileStaging by lazy { FileStaging(appContext) }

    val workManager: WorkManager by lazy { WorkManager.getInstance(appContext) }

    @Volatile
    private var telegramInstance: TdLibGateway? = null

    /** Real TDLib client; created on first use (needs credentials or session). */
    fun telegram(): TdLibGateway =
        telegramInstance ?: synchronized(this) {
            telegramInstance ?: TdLibGateway(appContext, keys, settings).also { telegramInstance = it }
        }

    /**
     * The vault is available without Telegram too: on-device mode never touches
     * this provider, so no TDLib client is created for users who only want a
     * local vault.
     */
    val vault: VaultRepository by lazy {
        VaultRepository(appContext, database, keys, settings) { telegram() }
    }

    /** Creates a fresh indexer; callers must close it (models are not thread-safe). */
    fun newIndexer(): AiIndexer = AiIndexer(appContext, database.mediaIndexDao(), database.peopleDao(), settings)

    fun close() {
        runCatching { telegramInstance?.close() }
    }
}
