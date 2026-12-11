package com.itamadersomajinc.mycloud.core.sync

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.itamadersomajinc.mycloud.TeleVaultApp
import com.itamadersomajinc.mycloud.core.data.db.BackupHistoryEntity
import com.itamadersomajinc.mycloud.core.data.db.SyncFolderFileEntity
import com.itamadersomajinc.mycloud.core.native.NativeCore
import com.itamadersomajinc.mycloud.core.util.TvLog
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Persistent SAF tree scan and real upload worker. Backup mode never deletes cloud data. */
class FolderSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val app = applicationContext as? TeleVaultApp ?: return@withContext Result.failure()
        val container = app.container
        val tree = inputData.getString(KEY_TREE_URI) ?: return@withContext Result.failure()
        val manual = inputData.getBoolean(KEY_MANUAL, false)
        val dao = container.database.offlineDao()
        val folder = dao.folder(tree) ?: return@withContext Result.failure()
        if (!folder.enabled || (!manual && !folder.automatic)) return@withContext Result.success()
        val started = System.currentTimeMillis()
        var scanned = 0
        var uploaded = 0
        var failed = 0
        var bytes = 0L
        dao.setFolderStatus(tree, "SCANNING")
        try {
            NativeCore.requireLoaded()
            val root = DocumentFile.fromTreeUri(applicationContext, Uri.parse(tree))
                ?: error("The selected folder permission is no longer available")
            check(root.canRead()) { "The selected folder cannot be read" }
            val prior = dao.folderFiles(tree)
            val byPath = prior.associateBy { it.relativePath }
            val seen = HashSet<String>()
            val pending = ArrayDeque<Pair<DocumentFile, String>>()
            pending.add(root to "")
            while (pending.isNotEmpty() && scanned < MAX_FILES && !isStopped) {
                val (directory, parentPath) = pending.removeFirst()
                for (child in directory.listFiles()) {
                    if (scanned >= MAX_FILES || isStopped) break
                    val relative = listOf(parentPath, child.name.orEmpty()).filter { it.isNotBlank() }.joinToString("/")
                    if (child.isDirectory) {
                        if (folder.includeSubfolders && pending.size < MAX_DIRECTORIES) pending.add(child to relative)
                        continue
                    }
                    if (!child.isFile || !allowed(child.type, child.name.orEmpty(), folder)) continue
                    scanned++
                    seen += relative
                    val name = child.name ?: "file"
                    val size = child.length().coerceAtLeast(0L)
                    val modified = child.lastModified().coerceAtLeast(0L)
                    val old = byPath[relative]
                    if (old != null && old.size == size && old.lastModified == modified && modified > 0L && old.state == "SYNCED") {
                        continue
                    }
                    try {
                        val staged = container.staging.stage(child.uri, name)
                        try {
                            val fingerprint = NativeCore.nativeBlake3File(staged.file.absolutePath)
                            if (old?.fingerprint == fingerprint && old.vaultFileId != null) {
                                dao.putFolderFile(old.copy(size = size, lastModified = modified, lastSeenAt = System.currentTimeMillis(), state = "SYNCED"))
                                continue
                            }
                            val renamed = prior.firstOrNull { it.relativePath !in seen && it.fingerprint == fingerprint && it.vaultFileId != null }
                            if (renamed != null) {
                                // Same content at a new path: update the local mapping without another upload.
                                dao.putFolderFile(
                                    SyncFolderFileEntity(tree, relative, name, size, modified, fingerprint, renamed.vaultFileId, "SYNCED", System.currentTimeMillis())
                                )
                                continue
                            }
                            dao.setFolderStatus(tree, "UPLOADING")
                            val uploadedFile = container.vault.upload(staged, source = "FOLDER_SYNC:$relative")
                            dao.putFolderFile(
                                SyncFolderFileEntity(tree, relative, name, size, modified, fingerprint, uploadedFile.id, "SYNCED", System.currentTimeMillis())
                            )
                            uploaded++
                            bytes += size
                        } finally {
                            container.staging.cleanup(staged.file)
                        }
                    } catch (t: Throwable) {
                        failed++
                        TvLog.w("FolderSync", "file sync failed (${t.javaClass.simpleName})")
                        dao.putFolderFile(
                            SyncFolderFileEntity(tree, relative, name, size, modified, old?.fingerprint.orEmpty(), old?.vaultFileId, "FAILED", System.currentTimeMillis())
                        )
                    }
                    setProgress(workDataOf(KEY_SCANNED to scanned, KEY_UPLOADED to uploaded, KEY_FAILED to failed, KEY_BYTES to bytes))
                }
            }
            // Local deletions are recorded but are never propagated to Telegram in Backup Mode.
            val now = System.currentTimeMillis()
            prior.filter { it.relativePath !in seen && it.state != "MISSING_LOCAL" }
                .forEach { dao.putFolderFile(it.copy(state = "MISSING_LOCAL", lastSeenAt = now)) }
            val finished = System.currentTimeMillis()
            dao.putFolder(folder.copy(lastSyncAt = finished, status = if (failed == 0) "COMPLETE" else "PARTIAL"))
            container.database.backupDao().insert(
                BackupHistoryEntity(
                    startedAt = started,
                    finishedAt = finished,
                    source = "FOLDER_SYNC:${folder.displayName}",
                    scanned = scanned,
                    uploaded = uploaded,
                    failed = failed,
                    bytes = bytes,
                    success = failed == 0,
                    message = if (failed == 0) null else "$failed item(s) need retry"
                )
            )
            if (failed > 0) Result.retry() else Result.success(workDataOf(KEY_UPLOADED to uploaded, KEY_FAILED to failed))
        } catch (t: Throwable) {
            dao.setFolderStatus(tree, "FAILED")
            TvLog.w("FolderSync", "folder scan failed (${t.javaClass.simpleName})")
            if (runAttemptCount < 5) Result.retry() else Result.failure(workDataOf(KEY_ERROR to "Folder permission or storage unavailable"))
        }
    }

    private fun allowed(type: String?, name: String, folder: com.itamadersomajinc.mycloud.core.data.db.SyncFolderEntity): Boolean {
        val mime = type.orEmpty().lowercase()
        val ext = name.substringAfterLast('.', "").lowercase()
        return when {
            mime.startsWith("image/") || ext in IMAGE_EXT -> folder.syncPhotos
            mime.startsWith("video/") || ext in VIDEO_EXT -> folder.syncVideos
            mime.startsWith("audio/") || ext in AUDIO_EXT -> folder.syncAudio
            else -> folder.syncDocuments
        }
    }

    companion object {
        const val TAG = "mycloud.folder.sync"
        const val KEY_TREE_URI = "tree_uri"
        const val KEY_MANUAL = "manual"
        const val KEY_SCANNED = "scanned"
        const val KEY_UPLOADED = "uploaded"
        const val KEY_FAILED = "failed"
        const val KEY_BYTES = "bytes"
        const val KEY_ERROR = "error"
        private const val MAX_FILES = 5000
        private const val MAX_DIRECTORIES = 2000
        private val IMAGE_EXT = setOf("jpg", "jpeg", "png", "webp", "heic", "gif", "bmp", "tif", "tiff")
        private val VIDEO_EXT = setOf("mp4", "m4v", "mkv", "webm", "mov", "3gp", "avi", "ts")
        private val AUDIO_EXT = setOf("mp3", "m4a", "aac", "flac", "wav", "ogg", "opus", "wma")
    }
}
