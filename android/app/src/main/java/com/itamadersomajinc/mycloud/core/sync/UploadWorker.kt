package com.itamadersomajinc.mycloud.core.sync

import android.content.Context
import android.net.Uri
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.itamadersomajinc.mycloud.TeleVaultApp
import com.itamadersomajinc.mycloud.core.model.UploadProgress
import com.itamadersomajinc.mycloud.core.telegram.AuthState
import com.itamadersomajinc.mycloud.core.util.TvLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Durable single-file upload. Manual uploads go through WorkManager so a
 * killed process resumes instead of losing progress, and so retry/backoff is
 * handled by the platform.
 */
class UploadWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val app = applicationContext as? TeleVaultApp ?: return@withContext Result.failure()
        val container = app.container
        val uriText = inputData.getString(KEY_URI) ?: return@withContext Result.failure()
        val name = inputData.getString(KEY_NAME)

        try {
            if (!container.settings.current().localMode) {
                val gateway = container.telegram()
                if (gateway.auth.value !is AuthState.Ready) gateway.awaitReady(45_000)
                if (gateway.auth.value !is AuthState.Ready) {
                    return@withContext Result.failure(workDataOf(KEY_ERROR to "Telegram session not authorized"))
                }
                container.vault.ensureChannel()
            }

            setProgress(workDataOf(KEY_PHASE to "PREPARING", KEY_NAME to (name ?: "File")))
            val staged = container.staging.stage(Uri.parse(uriText), name)

            var lastPercent = -1
            val file = container.vault.upload(staged, source = "MANUAL") { progress: UploadProgress ->
                val percent = (progress.fraction * 100).toInt()
                if (percent != lastPercent) {
                    lastPercent = percent
                    setProgressAsync(
                        workDataOf(
                            KEY_PHASE to progress.phase.name,
                            KEY_NAME to progress.fileName,
                            KEY_DONE to progress.bytesDone,
                            KEY_TOTAL to progress.bytesTotal,
                            KEY_INDEX to progress.chunkIndex,
                            KEY_COUNT to progress.chunkCount
                        )
                    )
                }
            }
            Result.success(
                workDataOf(
                    KEY_FILE_ID to file.id,
                    KEY_NAME to file.name,
                    KEY_PHASE to "DONE",
                    KEY_DONE to file.size,
                    KEY_TOTAL to file.size
                )
            )
        } catch (t: Throwable) {
            TvLog.e("UploadWorker", "upload failed", t)
            if (runAttemptCount < MAX_RETRIES) Result.retry()
            else Result.failure(workDataOf(KEY_ERROR to (t.message ?: "upload failed")))
        }
    }

    companion object {
        const val TAG = "televault.upload"
        const val KEY_URI = "uri"
        const val KEY_NAME = "name"
        const val KEY_FILE_ID = "fileId"
        const val KEY_ERROR = "error"
        const val KEY_PHASE = "phase"
        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"
        const val KEY_INDEX = "index"
        const val KEY_COUNT = "count"
        private const val MAX_RETRIES = 3
    }
}
