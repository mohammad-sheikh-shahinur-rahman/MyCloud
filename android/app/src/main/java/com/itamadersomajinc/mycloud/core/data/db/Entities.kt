package com.itamadersomajinc.mycloud.core.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "vault_files",
    indices = [
        Index("name"),
        Index("kind"),
        Index("createdAt"),
        Index("hash"),
        Index("isFavorite")
    ]
)
data class VaultFileEntity(
    @PrimaryKey val id: String,
    val name: String,
    val size: Long,
    val hash: String,
    val mimeType: String?,
    val kind: String,
    val encrypted: Boolean,
    val compressed: Boolean,
    val createdAt: Long,
    val modifiedAt: Long,
    val metadataMessageId: Long,
    val totalChunks: Int,
    val channelId: Long,
    val isFavorite: Boolean,
    val isTrashed: Boolean,
    val trashedAt: Long,
    val syncState: String,
    val localPreviewPath: String?,
    val localSize: Long
)

@Entity(
    tableName = "vault_chunks",
    primaryKeys = ["fileId", "chunkIndex"],
    foreignKeys = [
        ForeignKey(
            entity = VaultFileEntity::class,
            parentColumns = ["id"],
            childColumns = ["fileId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("fileId")]
)
data class VaultChunkEntity(
    val fileId: String,
    val chunkIndex: Int,
    val messageId: Long,
    val telegramFileId: Int,
    val size: Long,
    val offset: Long,
    val cipherHash: String,
    val plainHash: String,
    val channelId: Long,
    val uploaded: Boolean
)

@Entity(tableName = "upload_tasks", indices = [Index("state"), Index("fileId")])
data class UploadTaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val fileId: String,
    val localPath: String?,
    val uri: String?,
    val name: String,
    val size: Long,
    val mimeType: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val state: String,
    val attempts: Int,
    val lastError: String?,
    val bytesSent: Long,
    val encrypted: Boolean,
    val compressed: Boolean,
    val source: String
)

@Entity(tableName = "backup_history")
data class BackupHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val startedAt: Long,
    val finishedAt: Long,
    val source: String,
    val scanned: Int,
    val uploaded: Int,
    val failed: Int,
    val bytes: Long,
    val success: Boolean,
    val message: String?
)

@Entity(tableName = "media_index", primaryKeys = ["mediaId"])
data class MediaIndexEntity(
    val mediaId: Long,
    val ocrText: String,
    val labels: String,
    val perceptualHash: Long,
    val faceCount: Int,
    val scannedAt: Long,
    val embedding: ByteArray?
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is MediaIndexEntity) return false
        return mediaId == other.mediaId && scannedAt == other.scannedAt
    }

    override fun hashCode(): Int = mediaId.hashCode() * 31 + scannedAt.hashCode()
}

@Entity(tableName = "people")
data class PersonEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val createdAt: Long
)

@Entity(
    tableName = "faces",
    indices = [Index("personId"), Index("mediaId", unique = true)]
)
data class FaceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val personId: Long?,
    val mediaId: Long,
    val embedding: ByteArray,
    val confidence: Float,
    val createdAt: Long
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is FaceEntity) return false
        return id == other.id
    }

    override fun hashCode(): Int = id.hashCode()
}

@Entity(tableName = "favorites", primaryKeys = ["mediaId"])
data class FavoriteEntity(
    val mediaId: Long,
    val addedAt: Long
)

/** Maps a device MediaStore item to the vault file created by backup. */
@Entity(tableName = "media_backup", primaryKeys = ["mediaId"])
data class MediaBackupEntity(
    val mediaId: Long,
    val vaultFileId: String,
    val backedUpAt: Long,
    val bytes: Long
)

@Entity(tableName = "offline_copies", indices = [Index("fileId")])
data class OfflineCopyEntity(
    @PrimaryKey val fileId: String,
    val localPath: String,
    val byteSize: Long,
    val blake3: String,
    val downloadedAt: Long,
    val lastPlayedAt: Long = 0L,
    val resumePositionMs: Long = 0L
)

@Entity(tableName = "playback_history", indices = [Index("playedAt")])
data class PlaybackHistoryEntity(
    @PrimaryKey val fileId: String,
    val playedAt: Long,
    val positionMs: Long,
    val durationMs: Long,
    val playCount: Int
)

@Entity(tableName = "sync_folders", indices = [Index("enabled")])
data class SyncFolderEntity(
    @PrimaryKey val treeUri: String,
    val displayName: String,
    val enabled: Boolean = true,
    val automatic: Boolean = true,
    val wifiOnly: Boolean = true,
    val chargingOnly: Boolean = false,
    val syncPhotos: Boolean = true,
    val syncVideos: Boolean = true,
    val syncAudio: Boolean = true,
    val syncDocuments: Boolean = true,
    val includeSubfolders: Boolean = true,
    val duplicateDetection: Boolean = true,
    val mode: String = "BACKUP",
    val lastSyncAt: Long = 0L,
    val status: String = "IDLE"
)

@Entity(tableName = "sync_folder_files", primaryKeys = ["treeUri", "relativePath"])
data class SyncFolderFileEntity(
    val treeUri: String,
    val relativePath: String,
    val displayName: String,
    val size: Long,
    val lastModified: Long,
    val fingerprint: String,
    val vaultFileId: String?,
    val state: String,
    val lastSeenAt: Long
)

@Entity(tableName = "storage_accounts")
data class StorageAccountEntity(
    @PrimaryKey val telegramUserId: Long,
    val chatId: Long,
    val chatTitle: String,
    val pinnedIndexMessageId: Long,
    val initializedAt: Long,
    val state: String
)
