package com.itamadersomajinc.mycloud.core.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface VaultDao {

    @Query("SELECT * FROM vault_files WHERE isTrashed = 0 ORDER BY createdAt DESC")
    fun observeFiles(): Flow<List<VaultFileEntity>>

    @Query("SELECT * FROM vault_files WHERE isTrashed = 0 AND isFavorite = 1 ORDER BY createdAt DESC")
    fun observeFavorites(): Flow<List<VaultFileEntity>>

    @Query("SELECT * FROM vault_files WHERE isTrashed = 1 ORDER BY trashedAt DESC")
    fun observeTrash(): Flow<List<VaultFileEntity>>

    @Query("SELECT * FROM vault_files WHERE id = :id LIMIT 1")
    suspend fun getFile(id: String): VaultFileEntity?

    @Query("SELECT * FROM vault_files WHERE id = :id LIMIT 1")
    fun observeFile(id: String): Flow<VaultFileEntity?>

    @Query("SELECT * FROM vault_files WHERE hash = :hash AND size = :size AND isTrashed = 0 LIMIT 1")
    suspend fun findByDigest(hash: String, size: Long): VaultFileEntity?

    @Query(
        "SELECT * FROM vault_files WHERE hash = :hash AND size = :size AND isTrashed = 0 " +
            "AND channelId = 0 LIMIT 1"
    )
    suspend fun findLocalByDigest(hash: String, size: Long): VaultFileEntity?

    @Query(
        "SELECT * FROM vault_files WHERE hash = :hash AND size = :size AND isTrashed = 0 " +
            "AND channelId != 0 LIMIT 1"
    )
    suspend fun findCloudByDigest(hash: String, size: Long): VaultFileEntity?

    @Query("SELECT * FROM vault_files WHERE isTrashed = 0")
    suspend fun allFiles(): List<VaultFileEntity>

    @Query(
        """
        SELECT * FROM vault_files
        WHERE isTrashed = 0 AND (
            name LIKE '%' || :query || '%' COLLATE NOCASE
            OR IFNULL(mimeType, '') LIKE '%' || :query || '%' COLLATE NOCASE
            OR kind LIKE '%' || :query || '%' COLLATE NOCASE
        )
        ORDER BY createdAt DESC LIMIT 200
        """
    )
    suspend fun search(query: String): List<VaultFileEntity>

    @Query("SELECT * FROM vault_chunks WHERE fileId = :fileId ORDER BY chunkIndex ASC")
    suspend fun chunks(fileId: String): List<VaultChunkEntity>

    @Query("SELECT COUNT(*) FROM vault_files WHERE isTrashed = 0")
    fun observeFileCount(): Flow<Int>

    @Query("SELECT IFNULL(SUM(size), 0) FROM vault_files WHERE isTrashed = 0")
    fun observeTotalBytes(): Flow<Long>

    @Query("SELECT COUNT(*) FROM vault_files WHERE isTrashed = 0 AND kind = :kind")
    fun observeKindCount(kind: String): Flow<Int>

    @Query("SELECT COUNT(*) FROM vault_chunks")
    fun observeChunkCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFile(file: VaultFileEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFiles(files: List<VaultFileEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChunks(chunks: List<VaultChunkEntity>)

    @Query("DELETE FROM vault_files WHERE id = :id")
    suspend fun deleteFile(id: String)

    @Query("UPDATE vault_files SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: String, favorite: Boolean)

    @Query("UPDATE vault_files SET isTrashed = :trashed, trashedAt = :at WHERE id = :id")
    suspend fun setTrashed(id: String, trashed: Boolean, at: Long)

    @Query("UPDATE vault_files SET syncState = :state WHERE id = :id")
    suspend fun setSyncState(id: String, state: String)

    @Query("UPDATE vault_files SET localPreviewPath = :path WHERE id = :id")
    suspend fun setLocalPreview(id: String, path: String?)

    @Transaction
    suspend fun insertComplete(file: VaultFileEntity, chunks: List<VaultChunkEntity>) {
        upsertFile(file)
        upsertChunks(chunks)
    }
}

@Dao
interface UploadDao {

    @Query("SELECT * FROM upload_tasks WHERE state IN ('QUEUED', 'RUNNING', 'FAILED') ORDER BY createdAt ASC")
    suspend fun pending(): List<UploadTaskEntity>

    @Query("SELECT COUNT(*) FROM upload_tasks WHERE state IN ('QUEUED', 'RUNNING')")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT * FROM upload_tasks ORDER BY createdAt DESC LIMIT 100")
    fun observeRecent(): Flow<List<UploadTaskEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(task: UploadTaskEntity): Long

    @Query("UPDATE upload_tasks SET state = :state, updatedAt = :at, lastError = :error WHERE id = :id")
    suspend fun setState(id: Long, state: String, at: Long, error: String?)

    @Query("UPDATE upload_tasks SET bytesSent = :bytes, updatedAt = :at WHERE id = :id")
    suspend fun setProgress(id: Long, bytes: Long, at: Long)

    @Query("DELETE FROM upload_tasks WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM upload_tasks WHERE state = 'COMPLETE'")
    suspend fun clearCompleted()
}

@Dao
interface BackupDao {

    @Query("SELECT * FROM backup_history ORDER BY startedAt DESC LIMIT 50")
    fun observeHistory(): Flow<List<BackupHistoryEntity>>

    @Query("SELECT * FROM backup_history ORDER BY startedAt DESC LIMIT 1")
    suspend fun lastRun(): BackupHistoryEntity?

    @Query("SELECT MAX(finishedAt) FROM backup_history WHERE success = 1")
    fun observeLastSuccess(): Flow<Long?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(record: BackupHistoryEntity): Long

    @Query("DELETE FROM backup_history WHERE startedAt < :before")
    suspend fun prune(before: Long): Int
}

@Dao
interface MediaIndexDao {

    @Query("SELECT * FROM media_index WHERE mediaId = :mediaId LIMIT 1")
    suspend fun get(mediaId: Long): MediaIndexEntity?

    @Query("SELECT * FROM media_index WHERE mediaId IN (:ids)")
    suspend fun getMany(ids: List<Long>): List<MediaIndexEntity>

    @Query("SELECT mediaId FROM media_index WHERE ocrText LIKE '%' || :query || '%' COLLATE NOCASE OR labels LIKE '%' || :query || '%' COLLATE NOCASE")
    suspend fun searchMedia(query: String): List<Long>

    @Query("SELECT * FROM media_index WHERE perceptualHash != 0")
    suspend fun hashed(): List<MediaIndexEntity>

    @Query("SELECT COUNT(*) FROM media_index")
    fun observeIndexedCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM media_index WHERE ocrText != ''")
    fun observeOcrCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: MediaIndexEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<MediaIndexEntity>)

    @Query("DELETE FROM media_index WHERE mediaId = :mediaId")
    suspend fun delete(mediaId: Long)
}

@Dao
interface PeopleDao {

    @Query("SELECT * FROM people ORDER BY name COLLATE NOCASE ASC")
    fun observePeople(): Flow<List<PersonEntity>>

    @Query("SELECT * FROM people WHERE id = :id LIMIT 1")
    suspend fun person(id: Long): PersonEntity?

    @Query("SELECT * FROM faces WHERE personId IS NULL")
    suspend fun unassignedFaces(): List<FaceEntity>

    @Query("SELECT * FROM faces WHERE personId IS NOT NULL")
    suspend fun assignedFaces(): List<FaceEntity>

    @Query("SELECT * FROM faces WHERE mediaId = :mediaId")
    suspend fun facesForMedia(mediaId: Long): List<FaceEntity>

    @Query("SELECT mediaId FROM faces WHERE personId = :personId ORDER BY confidence DESC")
    suspend fun mediaForPerson(personId: Long): List<Long>

    @Query("SELECT COUNT(*) FROM faces WHERE personId IS NULL")
    fun observeUnassignedCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM faces")
    fun observeFaceCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPerson(person: PersonEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFace(face: FaceEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFaces(faces: List<FaceEntity>)

    @Query("UPDATE faces SET personId = :personId WHERE id = :faceId")
    suspend fun assignFace(faceId: Long, personId: Long)

    @Query("UPDATE people SET name = :name WHERE id = :id")
    suspend fun renamePerson(id: Long, name: String)

    @Query("DELETE FROM people WHERE id = :id")
    suspend fun deletePerson(id: Long)

    @Query("UPDATE faces SET personId = NULL WHERE personId = :personId")
    suspend fun detachFaces(personId: Long)
}

@Dao
interface FavoriteDao {

    @Query("SELECT mediaId FROM favorites")
    fun observeFavoriteIds(): Flow<List<Long>>

    @Query("SELECT mediaId FROM favorites")
    suspend fun favoriteIds(): List<Long>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun add(favorite: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE mediaId = :mediaId")
    suspend fun remove(mediaId: Long)
}

@Dao
interface MediaBackupDao {

    @Query("SELECT mediaId FROM media_backup")
    suspend fun backedUpIds(): List<Long>

    @Query("SELECT mediaId FROM media_backup")
    fun observeBackedUpIds(): Flow<List<Long>>

    @Query("SELECT * FROM media_backup WHERE mediaId = :mediaId LIMIT 1")
    suspend fun get(mediaId: Long): MediaBackupEntity?

    @Query("SELECT COUNT(*) FROM media_backup")
    fun observeCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: MediaBackupEntity)

    @Query("DELETE FROM media_backup")
    suspend fun clear()
}

@Dao
interface OfflineDao {
    @Query("SELECT * FROM offline_copies ORDER BY downloadedAt DESC")
    fun observeOffline(): Flow<List<OfflineCopyEntity>>

    @Query("SELECT * FROM offline_copies WHERE fileId = :fileId LIMIT 1")
    suspend fun offline(fileId: String): OfflineCopyEntity?

    @Query("SELECT IFNULL(SUM(byteSize), 0) FROM offline_copies")
    fun observeOfflineBytes(): Flow<Long>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putOffline(item: OfflineCopyEntity)

    @Query("DELETE FROM offline_copies WHERE fileId = :fileId")
    suspend fun removeOffline(fileId: String)

    @Query("SELECT * FROM playback_history ORDER BY playedAt DESC LIMIT 100")
    fun observeHistory(): Flow<List<PlaybackHistoryEntity>>

    @Query("SELECT * FROM playback_history WHERE fileId = :fileId LIMIT 1")
    suspend fun history(fileId: String): PlaybackHistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putHistory(item: PlaybackHistoryEntity)

    @Query("SELECT * FROM sync_folders ORDER BY displayName COLLATE NOCASE")
    fun observeFolders(): Flow<List<SyncFolderEntity>>

    @Query("SELECT * FROM sync_folders WHERE treeUri = :uri LIMIT 1")
    suspend fun folder(uri: String): SyncFolderEntity?

    @Query("SELECT * FROM sync_folders WHERE enabled = 1")
    suspend fun enabledFolders(): List<SyncFolderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putFolder(folder: SyncFolderEntity)

    @Query("DELETE FROM sync_folders WHERE treeUri = :uri")
    suspend fun removeFolder(uri: String)

    @Query("SELECT * FROM sync_folder_files WHERE treeUri = :uri")
    suspend fun folderFiles(uri: String): List<SyncFolderFileEntity>

    @Query("SELECT * FROM sync_folder_files WHERE treeUri = :uri AND relativePath = :path LIMIT 1")
    suspend fun folderFile(uri: String, path: String): SyncFolderFileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putFolderFile(file: SyncFolderFileEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putAccount(account: StorageAccountEntity)

    @Query("SELECT * FROM storage_accounts WHERE telegramUserId = :userId LIMIT 1")
    suspend fun account(userId: Long): StorageAccountEntity?

    @Query("UPDATE sync_folders SET status = :status WHERE treeUri = :uri")
    suspend fun setFolderStatus(uri: String, status: String)

    @Query("DELETE FROM storage_accounts WHERE telegramUserId = :userId")
    suspend fun removeAccount(userId: Long)
}
