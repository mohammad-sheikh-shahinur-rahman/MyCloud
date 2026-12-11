package com.itamadersomajinc.mycloud.core.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        VaultFileEntity::class,
        VaultChunkEntity::class,
        UploadTaskEntity::class,
        BackupHistoryEntity::class,
        MediaIndexEntity::class,
        PersonEntity::class,
        FaceEntity::class,
        FavoriteEntity::class,
        MediaBackupEntity::class,
        OfflineCopyEntity::class,
        PlaybackHistoryEntity::class,
        SyncFolderEntity::class,
        SyncFolderFileEntity::class,
        StorageAccountEntity::class
    ],
    version = 2,
    exportSchema = true
)
abstract class TeleVaultDatabase : RoomDatabase() {

    abstract fun vaultDao(): VaultDao
    abstract fun uploadDao(): UploadDao
    abstract fun backupDao(): BackupDao
    abstract fun mediaIndexDao(): MediaIndexDao
    abstract fun peopleDao(): PeopleDao
    abstract fun favoriteDao(): FavoriteDao
    abstract fun mediaBackupDao(): MediaBackupDao
    abstract fun offlineDao(): OfflineDao

    companion object {
        private val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS offline_copies (fileId TEXT NOT NULL, localPath TEXT NOT NULL, byteSize INTEGER NOT NULL, blake3 TEXT NOT NULL, downloadedAt INTEGER NOT NULL, lastPlayedAt INTEGER NOT NULL, resumePositionMs INTEGER NOT NULL, PRIMARY KEY(fileId))")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_offline_copies_fileId ON offline_copies(fileId)")
                db.execSQL("CREATE TABLE IF NOT EXISTS playback_history (fileId TEXT NOT NULL, playedAt INTEGER NOT NULL, positionMs INTEGER NOT NULL, durationMs INTEGER NOT NULL, playCount INTEGER NOT NULL, PRIMARY KEY(fileId))")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_playback_history_playedAt ON playback_history(playedAt)")
                db.execSQL("CREATE TABLE IF NOT EXISTS sync_folders (treeUri TEXT NOT NULL, displayName TEXT NOT NULL, enabled INTEGER NOT NULL, automatic INTEGER NOT NULL, wifiOnly INTEGER NOT NULL, chargingOnly INTEGER NOT NULL, syncPhotos INTEGER NOT NULL, syncVideos INTEGER NOT NULL, syncAudio INTEGER NOT NULL, syncDocuments INTEGER NOT NULL, includeSubfolders INTEGER NOT NULL, duplicateDetection INTEGER NOT NULL, mode TEXT NOT NULL, lastSyncAt INTEGER NOT NULL, status TEXT NOT NULL, PRIMARY KEY(treeUri))")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_sync_folders_enabled ON sync_folders(enabled)")
                db.execSQL("CREATE TABLE IF NOT EXISTS sync_folder_files (treeUri TEXT NOT NULL, relativePath TEXT NOT NULL, displayName TEXT NOT NULL, size INTEGER NOT NULL, lastModified INTEGER NOT NULL, fingerprint TEXT NOT NULL, vaultFileId TEXT, state TEXT NOT NULL, lastSeenAt INTEGER NOT NULL, PRIMARY KEY(treeUri, relativePath))")
                db.execSQL("CREATE TABLE IF NOT EXISTS storage_accounts (telegramUserId INTEGER NOT NULL, chatId INTEGER NOT NULL, chatTitle TEXT NOT NULL, pinnedIndexMessageId INTEGER NOT NULL, initializedAt INTEGER NOT NULL, state TEXT NOT NULL, PRIMARY KEY(telegramUserId))")
            }
        }

        fun build(context: Context): TeleVaultDatabase =
            Room.databaseBuilder(context, TeleVaultDatabase::class.java, "televault.db")
                .addMigrations(MIGRATION_1_2)
                .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
                .build()
    }
}
