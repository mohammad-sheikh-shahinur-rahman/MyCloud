package com.itamadersomajinc.mycloud.core.sync

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.itamadersomajinc.mycloud.MainActivity
import com.itamadersomajinc.mycloud.R
import com.itamadersomajinc.mycloud.TeleVaultApp
import com.itamadersomajinc.mycloud.core.AppContainer
import com.itamadersomajinc.mycloud.core.data.db.BackupHistoryEntity
import com.itamadersomajinc.mycloud.core.data.db.MediaBackupEntity
import com.itamadersomajinc.mycloud.core.model.UploadProgress
import com.itamadersomajinc.mycloud.core.telegram.AuthState
import com.itamadersomajinc.mycloud.core.util.TvLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Real camera-roll backup: scans MediaStore, uploads anything not yet in the
 * vault, indexes it with the on-device AI, and records a history entry.
 *
 * Constraints (Wi-Fi / charging) are enforced by WorkManager from user
 * settings; nothing is uploaded when the app is not authorized.
 */
class BackupWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {

    private val tag = "BackupWorker"

    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo("Preparing backup…", 0, 0)

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val app = applicationContext as? TeleVaultApp ?: return@withContext Result.failure()
        val container = app.container
        val source = inputData.getString(KEY_SOURCE) ?: "MANUAL"
        val prefs = container.settings.current()

        if (!hasMediaPermission()) {
            TvLog.w(tag, "media permission missing; backup skipped")
            return@withContext Result.failure(
                androidx.work.workDataOf(KEY_MESSAGE to "Media permission not granted")
            )
        }

        val startedAt = System.currentTimeMillis()
        var scanned = 0
        var uploaded = 0
        var failed = 0
        var bytes = 0L
        var message: String? = null

        try {
            if (!prefs.localMode) {
                val gateway = container.telegram()
                val state = container.telegram().auth.value
                if (state !is AuthState.Ready) {
                    gateway.awaitReady(30_000)
                }
                if (gateway.auth.value !is AuthState.Ready) {
                    message = "Telegram session not authorized"
                    return@withContext finish(container, startedAt, source, scanned, uploaded, failed, bytes, false, message)
                }
                container.vault.ensureChannel()
            }

            val doneIds = container.database.mediaBackupDao().backedUpIds().toHashSet()
            val items = container.mediaStore.allMedia(includeVideos = prefs.backupVideos)
            scanned = items.size

            var indexer = container.newIndexer()
            try {
                val pending = items.asSequence()
                    .filter { it.id !in doneIds }
                    .take(MAX_PER_RUN)
                    .toList()

                setForeground(foregroundInfo("Backing up ${pending.size} item(s)…", 0, pending.size))

                pending.forEachIndexed { position, item ->
                    if (isStopped) return@forEachIndexed
                    try {
                        setForeground(
                            foregroundInfo("Uploading ${item.name}", position, pending.size)
                        )
                        val staged = container.staging.stage(item.uri, item.name)
                        val file = container.vault.upload(staged, source = source) { progress: UploadProgress ->
                            if (progress.phase == UploadProgress.Phase.UPLOADING) {
                                // Progress notifications are intentionally coarse to
                                // keep the notification rate low.
                            }
                        }
                        container.database.mediaBackupDao().upsert(
                            MediaBackupEntity(item.id, file.id, System.currentTimeMillis(), item.sizeBytes)
                        )
                        uploaded++
                        bytes += item.sizeBytes
                        runCatching { indexer.index(item) }
                    } catch (t: Throwable) {
                        failed++
                        TvLog.w(tag, "backup failed for ${item.name}", t)
                    }
                }
            } finally {
                runCatching { indexer.close() }
            }

            container.settings.setLastBackupAt(System.currentTimeMillis())
            if (failed > 0 && uploaded == 0) Result.retry()
            else finish(container, startedAt, source, scanned, uploaded, failed, bytes, true, message)
        } catch (t: Throwable) {
            TvLog.e(tag, "backup run failed", t)
            finish(container, startedAt, source, scanned, uploaded, failed, bytes, false, t.message)
        }
    }

    private suspend fun finish(
        container: AppContainer,
        startedAt: Long,
        source: String,
        scanned: Int,
        uploaded: Int,
        failed: Int,
        bytes: Long,
        success: Boolean,
        message: String?
    ): Result {
        container.database.backupDao().insert(
            BackupHistoryEntity(
                startedAt = startedAt,
                finishedAt = System.currentTimeMillis(),
                source = source,
                scanned = scanned,
                uploaded = uploaded,
                failed = failed,
                bytes = bytes,
                success = success,
                message = message
            )
        )
        return if (success) Result.success(
            androidx.work.workDataOf(
                KEY_UPLOADED to uploaded,
                KEY_FAILED to failed,
                KEY_BYTES to bytes
            )
        ) else Result.failure(androidx.work.workDataOf(KEY_MESSAGE to (message ?: "Backup failed")))
    }

    private fun hasMediaPermission(): Boolean {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
                Manifest.permission.READ_MEDIA_IMAGES
            else Manifest.permission.READ_MEDIA_IMAGES
        } else Manifest.permission.READ_EXTERNAL_STORAGE
        return ContextCompat.checkSelfPermission(applicationContext, permission) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun foregroundInfo(text: String, done: Int, total: Int): ForegroundInfo {
        val intent = Intent(applicationContext, MainActivity::class.java)
        val pending = PendingIntent.getActivity(
            applicationContext,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(applicationContext, TeleVaultApp.CHANNEL_BACKUP)
            .setContentTitle("MyCloud backup")
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_stat_vault)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(pending)
        if (total > 0) builder.setProgress(total, done, false)
        else builder.setProgress(0, 0, true)
        val notification: Notification = builder.build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val TAG = "televault.backup"
        const val KEY_SOURCE = "source"
        const val KEY_MESSAGE = "message"
        const val KEY_UPLOADED = "uploaded"
        const val KEY_FAILED = "failed"
        const val KEY_BYTES = "bytes"
        private const val NOTIFICATION_ID = 4211
        private const val MAX_PER_RUN = 40
    }
}
