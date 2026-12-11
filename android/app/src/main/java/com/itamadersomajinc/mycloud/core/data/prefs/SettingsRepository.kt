package com.itamadersomajinc.mycloud.core.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore("mycloud.settings")

/**
 * User-controlled privacy and storage settings. All values persist locally only;
 * nothing is uploaded and there is no analytics backend.
 */
class SettingsRepository(private val context: Context) {

    data class Settings(
        val onboarded: Boolean = false,
        val clientSideEncryption: Boolean = true,
        val compressUploads: Boolean = true,
        val chunkSizeMb: Int = 20,
        val wifiOnlyBackup: Boolean = true,
        val chargeOnlyBackup: Boolean = false,
        val autoBackupEnabled: Boolean = false,
        val backupVideos: Boolean = true,
        val backupFolderUri: String? = null,
        val biometricLock: Boolean = false,
        val autoLockMinutes: Int = 5,
        val channelTitle: String = "MyCloud Private Storage",
        val aiIndexing: Boolean = true,
        val ocrEnabled: Boolean = true,
        val banglaOcrEnabled: Boolean = true,
        val labelCategories: Boolean = true,
        val duplicateDetection: Boolean = true,
        val faceClustering: Boolean = true,
        val lastBackupAt: Long = 0L,
        val storageChatId: Long = 0L,
        val pinnedIndexMessageId: Long = 0L,
        val offlineCacheLimitGb: Int = 20,
        val telegramApiId: Int = 0,
        val telegramApiHash: String = "",
        /** On-device vault only; no Telegram account or network transport is used. */
        val localMode: Boolean = false
    )

    val settings: Flow<Settings> = context.settingsStore.data.map { p ->
        Settings(
            onboarded = p[KEY_ONBOARDED] ?: false,
            clientSideEncryption = p[KEY_CLIENT_SIDE] ?: true,
            compressUploads = p[KEY_COMPRESS] ?: true,
            chunkSizeMb = p[KEY_CHUNK_MB] ?: 20,
            wifiOnlyBackup = p[KEY_WIFI_ONLY] ?: true,
            chargeOnlyBackup = p[KEY_CHARGE_ONLY] ?: false,
            autoBackupEnabled = p[KEY_AUTO_BACKUP] ?: false,
            backupVideos = p[KEY_BACKUP_VIDEOS] ?: true,
            backupFolderUri = p[KEY_BACKUP_FOLDER],
            biometricLock = p[KEY_BIOMETRIC] ?: false,
            autoLockMinutes = p[KEY_AUTO_LOCK_MIN] ?: 5,
            channelTitle = p[KEY_CHANNEL_TITLE] ?: "MyCloud Private Storage",
            aiIndexing = p[KEY_AI] ?: true,
            ocrEnabled = p[KEY_OCR] ?: true,
            banglaOcrEnabled = p[KEY_OCR_BN] ?: true,
            labelCategories = p[KEY_LABELS] ?: true,
            duplicateDetection = p[KEY_DUPLICATES] ?: true,
            faceClustering = p[KEY_FACES] ?: true,
            lastBackupAt = p[KEY_LAST_BACKUP] ?: 0L,
            storageChatId = p[KEY_CHAT_ID] ?: 0L,
            pinnedIndexMessageId = p[KEY_PINNED] ?: 0L,
            offlineCacheLimitGb = p[KEY_OFFLINE_CACHE_GB] ?: 20,
            telegramApiId = p[KEY_TELEGRAM_API_ID] ?: 0,
            telegramApiHash = p[KEY_TELEGRAM_API_HASH] ?: "",
            localMode = p[KEY_LOCAL_MODE] ?: false
        )
    }

    suspend fun current(): Settings = settings.first()

    suspend fun setOnboarded(value: Boolean) = put { it[KEY_ONBOARDED] = value }
    suspend fun setClientSideEncryption(value: Boolean) = put { it[KEY_CLIENT_SIDE] = value }
    suspend fun setCompressUploads(value: Boolean) = put { it[KEY_COMPRESS] = value }
    suspend fun setChunkSizeMb(value: Int) = put { it[KEY_CHUNK_MB] = value.coerceIn(5, 50) }
    suspend fun setWifiOnlyBackup(value: Boolean) = put { it[KEY_WIFI_ONLY] = value }
    suspend fun setChargeOnlyBackup(value: Boolean) = put { it[KEY_CHARGE_ONLY] = value }
    suspend fun setAutoBackupEnabled(value: Boolean) = put { it[KEY_AUTO_BACKUP] = value }
    suspend fun setBackupVideos(value: Boolean) = put { it[KEY_BACKUP_VIDEOS] = value }
    suspend fun setBackupFolderUri(value: String?) = put {
        if (value == null) it.remove(KEY_BACKUP_FOLDER) else it[KEY_BACKUP_FOLDER] = value
    }
    suspend fun setBiometricLock(value: Boolean) = put { it[KEY_BIOMETRIC] = value }
    suspend fun setAutoLockMinutes(value: Int) = put { it[KEY_AUTO_LOCK_MIN] = value.coerceIn(0, 60) }
    suspend fun setChannelTitle(value: String) = put { it[KEY_CHANNEL_TITLE] = value.ifBlank { "MyCloud Storage" } }
    suspend fun setAiIndexing(value: Boolean) = put { it[KEY_AI] = value }
    suspend fun setOcrEnabled(value: Boolean) = put { it[KEY_OCR] = value }
    suspend fun setBanglaOcrEnabled(value: Boolean) = put { it[KEY_OCR_BN] = value }
    suspend fun setLabelCategories(value: Boolean) = put { it[KEY_LABELS] = value }
    suspend fun setDuplicateDetection(value: Boolean) = put { it[KEY_DUPLICATES] = value }
    suspend fun setFaceClustering(value: Boolean) = put { it[KEY_FACES] = value }
    suspend fun setLastBackupAt(value: Long) = put { it[KEY_LAST_BACKUP] = value }
    suspend fun setOfflineCacheLimitGb(value: Int) = put { it[KEY_OFFLINE_CACHE_GB] = value.coerceIn(1, 200) }
    suspend fun setStorageChannel(chatId: Long, pinnedMessageId: Long) = put {
        it[KEY_CHAT_ID] = chatId
        it[KEY_PINNED] = pinnedMessageId
    }

    suspend fun clearStorageChannel() = put {
        it.remove(KEY_CHAT_ID)
        it.remove(KEY_PINNED)
    }

    suspend fun setTelegramApiCredentials(apiId: Int, apiHash: String) = put {
        it[KEY_TELEGRAM_API_ID] = apiId
        it[KEY_TELEGRAM_API_HASH] = apiHash
    }

    suspend fun clearTelegramApiCredentials() = put {
        it.remove(KEY_TELEGRAM_API_ID)
        it.remove(KEY_TELEGRAM_API_HASH)
    }

    suspend fun setLocalMode(value: Boolean) = put { it[KEY_LOCAL_MODE] = value }

    private suspend fun put(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.settingsStore.edit { prefs -> block(prefs) }
    }

    private companion object {
        val KEY_ONBOARDED = booleanPreferencesKey("onboarded")
        val KEY_CLIENT_SIDE = booleanPreferencesKey("client_side_encryption")
        val KEY_COMPRESS = booleanPreferencesKey("compress_uploads")
        val KEY_CHUNK_MB = intPreferencesKey("chunk_size_mb")
        val KEY_WIFI_ONLY = booleanPreferencesKey("wifi_only")
        val KEY_CHARGE_ONLY = booleanPreferencesKey("charge_only")
        val KEY_AUTO_BACKUP = booleanPreferencesKey("auto_backup")
        val KEY_BACKUP_VIDEOS = booleanPreferencesKey("backup_videos")
        val KEY_BACKUP_FOLDER = stringPreferencesKey("backup_folder_uri")
        val KEY_BIOMETRIC = booleanPreferencesKey("biometric_lock")
        val KEY_AUTO_LOCK_MIN = intPreferencesKey("auto_lock_minutes")
        val KEY_CHANNEL_TITLE = stringPreferencesKey("channel_title")
        val KEY_AI = booleanPreferencesKey("ai_indexing")
        val KEY_OCR = booleanPreferencesKey("ocr")
        val KEY_OCR_BN = booleanPreferencesKey("ocr_bangla")
        val KEY_LABELS = booleanPreferencesKey("labels")
        val KEY_DUPLICATES = booleanPreferencesKey("duplicates")
        val KEY_FACES = booleanPreferencesKey("faces")
        val KEY_LAST_BACKUP = longPreferencesKey("last_backup_at")
        val KEY_CHAT_ID = longPreferencesKey("storage_chat_id")
        val KEY_PINNED = longPreferencesKey("pinned_index_message_id")
        val KEY_OFFLINE_CACHE_GB = intPreferencesKey("offline_cache_limit_gb")
        val KEY_TELEGRAM_API_ID = intPreferencesKey("telegram_api_id")
        val KEY_TELEGRAM_API_HASH = stringPreferencesKey("telegram_api_hash")
        val KEY_LOCAL_MODE = booleanPreferencesKey("local_mode")
    }
}
