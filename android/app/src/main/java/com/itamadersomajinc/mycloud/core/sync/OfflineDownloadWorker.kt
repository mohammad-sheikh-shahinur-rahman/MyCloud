package com.itamadersomajinc.mycloud.core.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.itamadersomajinc.mycloud.TeleVaultApp
import com.itamadersomajinc.mycloud.core.model.UploadProgress
import com.itamadersomajinc.mycloud.core.util.TvLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Persisted, retryable download into MyCloud's private offline cache. */
class OfflineDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val fileId = inputData.getString(KEY_FILE_ID) ?: return@withContext Result.failure()
        val app = applicationContext as? TeleVaultApp ?: return@withContext Result.failure()
        try {
            setProgress(workDataOf(KEY_FILE_ID to fileId, KEY_PHASE to "DOWNLOADING", KEY_DONE to 0L, KEY_TOTAL to 0L))
            val copy = app.container.vault.makeAvailableOffline(fileId) { p ->
                setProgressAsync(
                    workDataOf(
                        KEY_FILE_ID to fileId,
                        KEY_NAME to p.fileName,
                        KEY_PHASE to p.phase.name,
                        KEY_DONE to p.bytesDone,
                        KEY_TOTAL to p.bytesTotal,
                        KEY_INDEX to p.chunkIndex,
                        KEY_COUNT to p.chunkCount
                    )
                )
            }
            Result.success(workDataOf(KEY_FILE_ID to fileId, KEY_PATH to copy.localPath, KEY_BYTES to copy.byteSize))
        } catch (t: Throwable) {
            TvLog.w("OfflineDownload", "offline download failed (${t.javaClass.simpleName})")
            if (runAttemptCount < 8) Result.retry() else Result.failure(workDataOf(KEY_ERROR to "Offline download failed; retry from Downloads"))
        }
    }

    companion object {
        const val TAG = "mycloud.offline.download"
        const val KEY_FILE_ID = "file_id"
        const val KEY_NAME = "name"
        const val KEY_PATH = "path"
        const val KEY_BYTES = "bytes"
        const val KEY_DONE = "bytes_done"
        const val KEY_TOTAL = "bytes_total"
        const val KEY_INDEX = "chunk_index"
        const val KEY_COUNT = "chunk_count"
        const val KEY_PHASE = "phase"
        const val KEY_ERROR = "error"
    }
}
