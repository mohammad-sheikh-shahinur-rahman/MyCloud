package com.itamadersomajinc.mycloud.core.model

import android.net.Uri

/** Logical kind of a vault entry, used for filters and icons. */
enum class FileKind {
    PHOTO, VIDEO, AUDIO, DOCUMENT, ARCHIVE, OTHER;

    companion object {
        fun fromMime(mime: String?, name: String): FileKind {
            val m = mime?.lowercase().orEmpty()
            val ext = name.substringAfterLast('.', "").lowercase()
            return when {
                m.startsWith("image/") || ext in setOf("jpg", "jpeg", "png", "webp", "heic", "gif", "bmp", "tif", "tiff") -> PHOTO
                m.startsWith("video/") || ext in setOf("mp4", "m4v", "mkv", "webm", "mov", "3gp", "avi", "ts") -> VIDEO
                m.startsWith("audio/") || ext in setOf("mp3", "m4a", "aac", "flac", "wav", "ogg", "opus", "wma") -> AUDIO
                m == "application/pdf" || m.startsWith("text/") ||
                    ext in setOf("doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "csv", "json") -> DOCUMENT
                ext in setOf("zip", "rar", "7z", "tar", "gz", "xz", "bz2", "zst") -> ARCHIVE
                else -> OTHER
            }
        }
    }
}

enum class SyncState { LOCAL_ONLY, QUEUED, UPLOADING, SYNCED, FAILED }

/** One encrypted chunk stored as a Telegram document. */
data class ChunkRef(
    val index: Int,
    val messageId: Long = 0L,
    val fileId: Int = 0,
    val size: Long = 0L,
    val offset: Long = 0L,
    val cipherHash: String = "",
    val plainHash: String = "",
    val channelId: Long = 0L,
    val uploaded: Boolean = false
)

/** A file registered in the vault (mirrors the desktop FileMetadata JSON). */
data class VaultFile(
    val id: String,
    val name: String,
    val size: Long,
    val hash: String,
    val mimeType: String?,
    val kind: FileKind,
    val chunks: List<ChunkRef> = emptyList(),
    val encrypted: Boolean = true,
    val compressed: Boolean = false,
    val createdAt: Long,
    val modifiedAt: Long,
    val metadataMessageId: Long = 0L,
    val totalChunks: Int = chunks.size,
    val channelId: Long = 0L,
    val isFavorite: Boolean = false,
    val isTrashed: Boolean = false,
    val trashedAt: Long = 0L,
    val syncState: SyncState = SyncState.SYNCED,
    val localPreviewPath: String? = null,
    val localSize: Long = 0L
) {
    val compressionRatio: Double?
        get() = if (!compressed || chunks.isEmpty() || size <= 0L) null
        else chunks.sumOf { it.size }.toDouble() / size.toDouble()
}

/** A device media item exposed by MediaStore. */
data class MediaItem(
    val id: Long,
    val uri: Uri,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val dateAddedMs: Long,
    val dateTakenMs: Long,
    val bucketId: String,
    val bucketName: String,
    val relativePath: String,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val isVideo: Boolean
) {
    val sortDateMs: Long get() = if (dateTakenMs > 0L) dateTakenMs else dateAddedMs
}

data class AlbumSummary(
    val bucketId: String,
    val name: String,
    val itemCount: Int,
    val coverUri: Uri?,
    val isVaultAlbum: Boolean = false
)

data class PersonSummary(
    val id: Long,
    val name: String,
    val faceCount: Int,
    val coverMediaId: Long?
)

data class VaultStats(
    val files: Int = 0,
    val photos: Int = 0,
    val videos: Int = 0,
    val bytes: Long = 0L,
    val chunks: Int = 0,
    val lastSyncAt: Long = 0L
)

data class UploadProgress(
    val fileName: String,
    val chunkIndex: Int,
    val chunkCount: Int,
    val bytesDone: Long,
    val bytesTotal: Long,
    val phase: Phase
) {
    enum class Phase { PREPARING, ENCRYPTING, UPLOADING, FINALIZING, DONE, FAILED }
    val fraction: Float
        get() = if (bytesTotal <= 0L) 0f else (bytesDone.toDouble() / bytesTotal).toFloat().coerceIn(0f, 1f)
}

data class DownloadProgress(
    val fileName: String,
    val chunkIndex: Int,
    val chunkCount: Int,
    val bytesDone: Long,
    val bytesTotal: Long,
    val phase: UploadProgress.Phase
) {
    val fraction: Float
        get() = if (bytesTotal <= 0L) 0f else (bytesDone.toDouble() / bytesTotal).toFloat().coerceIn(0f, 1f)
}

data class BackupRecord(
    val id: Long,
    val startedAt: Long,
    val finishedAt: Long,
    val source: Source,
    val scanned: Int,
    val uploaded: Int,
    val failed: Int,
    val bytes: Long,
    val success: Boolean,
    val message: String?
) {
    enum class Source { CAMERA, FOLDER, MANUAL, RESTORE }
}

data class AiDescription(
    val ocrText: String = "",
    val labels: List<String> = emptyList(),
    val faceCount: Int = 0,
    val perceptualHash: Long = 0L,
    val embedding: FloatArray? = null
)

data class SearchQuery(
    val text: String = "",
    val kinds: Set<FileKind> = emptySet(),
    val favoritesOnly: Boolean = false,
    val vaultOnly: Boolean = false,
    val fromMs: Long? = null,
    val toMs: Long? = null
)

data class StorageChannel(
    val chatId: Long,
    val title: String,
    val pinnedIndexMessageId: Long
)

/** Result of verifying a file against its stored hashes. */
data class VerifyReport(
    val fileId: String,
    val fileName: String,
    val chunksChecked: Int,
    val chunksFailed: Int,
    val ok: Boolean,
    val details: List<String> = emptyList()
)
