package com.itamadersomajinc.mycloud.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.workDataOf
import com.itamadersomajinc.mycloud.core.AppContainer
import com.itamadersomajinc.mycloud.core.model.DownloadProgress
import com.itamadersomajinc.mycloud.core.model.UploadProgress
import com.itamadersomajinc.mycloud.core.model.VaultFile
import com.itamadersomajinc.mycloud.core.model.VaultStats
import com.itamadersomajinc.mycloud.core.model.VerifyReport
import com.itamadersomajinc.mycloud.core.sync.UploadWorker
import com.itamadersomajinc.mycloud.core.sync.OfflineDownloadWorker
import com.itamadersomajinc.mycloud.core.util.TvLog
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Vault file management: real uploads, downloads, verification and deletion. */
class VaultViewModel(private val container: AppContainer) : ViewModel() {

    val files: StateFlow<List<VaultFile>> = container.vault.files
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val offlineCopies = container.vault.offlineCopies
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val playbackHistory = container.database.offlineDao().observeHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _stats = MutableStateFlow(VaultStats())
    val stats: StateFlow<VaultStats> = _stats.asStateFlow()

    private val _uploads = MutableStateFlow<List<UploadProgress>>(emptyList())
    val uploads: StateFlow<List<UploadProgress>> = _uploads.asStateFlow()

    private val _download = MutableStateFlow<DownloadProgress?>(null)
    val download: StateFlow<DownloadProgress?> = _download.asStateFlow()

    private val _downloadJobs = MutableStateFlow<List<WorkInfo>>(emptyList())
    val downloadJobs: StateFlow<List<WorkInfo>> = _downloadJobs.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _verifying = MutableStateFlow(false)
    val verifying: StateFlow<Boolean> = _verifying.asStateFlow()

    private val _lastVerify = MutableStateFlow<VerifyReport?>(null)
    val lastVerify: StateFlow<VerifyReport?> = _lastVerify.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { container.vault.stats() }.onSuccess { _stats.value = it }
        }
        observeUploads()
        observeDownloads()
    }

    private fun observeUploads() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                container.workManager
                    .getWorkInfosByTagFlow(UploadWorker.TAG)
                    .collect { infos ->
                        _uploads.value = infos.mapNotNull { info -> info.toProgress() }
                        infos.filter { it.state == WorkInfo.State.SUCCEEDED }
                            .forEach { info ->
                                val name = info.outputData.getString(UploadWorker.KEY_NAME)
                                if (name != null) _message.value = "Uploaded $name"
                            }
                        runCatching { container.vault.stats() }.onSuccess { _stats.value = it }
                    }
            }.onFailure { TvLog.w("VaultViewModel", "upload observation failed", it) }
        }
    }

    private fun observeDownloads() {
        viewModelScope.launch(Dispatchers.IO) {
            container.workManager.getWorkInfosByTagFlow(OfflineDownloadWorker.TAG).collect { infos ->
                _downloadJobs.value = infos
                val active = infos.firstOrNull { it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED }
                if (active == null) {
                    _download.value = null
                } else {
                    val data = active.progress
                    val title = data.getString(OfflineDownloadWorker.KEY_NAME) ?: "Downloading media"
                    _download.value = DownloadProgress(
                        title,
                        data.getInt(OfflineDownloadWorker.KEY_INDEX, 0),
                        data.getInt(OfflineDownloadWorker.KEY_COUNT, 0),
                        data.getLong(OfflineDownloadWorker.KEY_DONE, 0L),
                        data.getLong(OfflineDownloadWorker.KEY_TOTAL, 0L),
                        UploadProgress.Phase.UPLOADING
                    )
                }
                infos.filter { it.state == WorkInfo.State.FAILED }.forEach {
                    _message.value = "Offline download failed. Open Downloads to retry."
                }
                infos.filter { it.state == WorkInfo.State.SUCCEEDED }.forEach {
                    _message.value = "Media is available offline"
                }
            }
        }
    }

    private fun WorkInfo.toProgress(): UploadProgress? {
        if (state == WorkInfo.State.SUCCEEDED || state == WorkInfo.State.FAILED) return null
        val progress = progress
        val name = progress.getString(UploadWorker.KEY_NAME) ?: return null
        val done = progress.getLong(UploadWorker.KEY_DONE, 0L)
        val total = progress.getLong(UploadWorker.KEY_TOTAL, 0L)
        val index = progress.getInt(UploadWorker.KEY_INDEX, 0)
        val count = progress.getInt(UploadWorker.KEY_COUNT, 0)
        val phase = when (progress.getString(UploadWorker.KEY_PHASE)) {
            "PREPARING" -> UploadProgress.Phase.PREPARING
            "ENCRYPTING" -> UploadProgress.Phase.ENCRYPTING
            "FINALIZING" -> UploadProgress.Phase.FINALIZING
            "DONE" -> UploadProgress.Phase.DONE
            else -> UploadProgress.Phase.UPLOADING
        }
        return UploadProgress(name, index, count, done, total, phase)
    }

    fun upload(context: Context, uri: Uri, name: String?) {
        val request = androidx.work.OneTimeWorkRequestBuilder<UploadWorker>()
            .setInputData(
                workDataOf(
                    UploadWorker.KEY_URI to uri.toString(),
                    UploadWorker.KEY_NAME to name
                )
            )
            .addTag(UploadWorker.TAG)
            .build()
        container.workManager.enqueue(request)
        _message.value = "Upload queued"
    }

    fun downloadTo(file: VaultFile, target: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val cache = File(container.appContext.cacheDir, "downloads/${file.name}")
                .apply { parentFile?.mkdirs() }
            runCatching {
                container.vault.download(file.id, cache) { progress -> _download.value = progress }
                container.appContext.contentResolver.openOutputStream(target)?.use { out ->
                    cache.inputStream().use { it.copyTo(out) }
                } ?: error("Cannot open the destination")
            }.onSuccess {
                _message.value = "Saved ${file.name}"
            }.onFailure {
                _message.value = "Download failed: ${it.message}"
            }
            _download.value = null
        }
    }

    fun makeAvailableOffline(file: VaultFile) {
        val request = androidx.work.OneTimeWorkRequestBuilder<OfflineDownloadWorker>()
            .setInputData(workDataOf(OfflineDownloadWorker.KEY_FILE_ID to file.id))
            .addTag(OfflineDownloadWorker.TAG)
            .addTag("${OfflineDownloadWorker.TAG}.${file.id}")
            .build()
        container.workManager.enqueueUniqueWork(
            "mycloud-offline-${file.id}",
            androidx.work.ExistingWorkPolicy.KEEP,
            request
        )
        _message.value = "Download queued for offline use"
    }

    suspend fun ensureOfflinePath(file: VaultFile): String {
        offlinePath(file.id)?.let { return it }
        val name = "mycloud-offline-${file.id}"
        val request = androidx.work.OneTimeWorkRequestBuilder<OfflineDownloadWorker>()
            .setInputData(workDataOf(OfflineDownloadWorker.KEY_FILE_ID to file.id))
            .addTag(OfflineDownloadWorker.TAG)
            .addTag("${OfflineDownloadWorker.TAG}.${file.id}")
            .build()
        container.workManager.enqueueUniqueWork(name, androidx.work.ExistingWorkPolicy.KEEP, request)
        val finished = kotlinx.coroutines.withTimeout(30 * 60_000L) {
            container.workManager.getWorkInfosForUniqueWorkFlow(name).first { infos ->
                infos.any { it.state == WorkInfo.State.SUCCEEDED || it.state == WorkInfo.State.FAILED }
            }.firstOrNull { it.state == WorkInfo.State.SUCCEEDED || it.state == WorkInfo.State.FAILED }
        } ?: error("Offline download did not finish")
        if (finished.state != WorkInfo.State.SUCCEEDED) error("Offline download failed")
        return offlinePath(file.id) ?: finished.outputData.getString(OfflineDownloadWorker.KEY_PATH)
            ?.takeIf { File(it).isFile } ?: error("Offline copy is unavailable")
    }

    fun cancelOfflineDownload(fileId: String) {
        container.workManager.cancelUniqueWork("mycloud-offline-$fileId")
    }

    fun retryOfflineDownload(file: VaultFile) = makeAvailableOffline(file)

    fun removeOfflineCopy(file: VaultFile) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { container.vault.removeOfflineCopy(file.id) }
                .onSuccess {
                    _message.value = if (file.channelId == 0L) {
                        "Removed the offline copy from this device."
                    } else {
                        "Removed offline copy. Your cloud file is unchanged."
                    }
                }
                .onFailure { _message.value = "Couldn't remove the offline copy" }
        }
    }

    suspend fun offlinePath(fileId: String): String? = container.vault.offlineCopy(fileId)
        ?.takeIf { File(it.localPath).isFile }?.localPath

    fun recordPlayback(fileId: String, positionMs: Long, durationMs: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { container.vault.recordPlayback(fileId, positionMs, durationMs) }
        }
    }

    suspend fun playbackPosition(fileId: String): Long = container.vault.playbackPosition(fileId)

    /** Decrypts to cache and opens the system share sheet. */
    fun share(file: VaultFile) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val exported = container.vault.exportToCache(file.id)
                val uri = androidx.core.content.FileProvider.getUriForFile(
                    container.appContext,
                    "${container.appContext.packageName}.fileprovider",
                    exported
                )
                val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = file.mimeType ?: "*/*"
                    putExtra(android.content.Intent.EXTRA_STREAM, uri)
                    addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                container.appContext.startActivity(
                    android.content.Intent.createChooser(intent, "Share ${file.name}").apply {
                        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            }.onFailure { _message.value = "Export failed: ${it.message}" }
        }
    }

    fun download(file: VaultFile, destination: File) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                container.vault.download(file.id, destination) { progress ->
                    _download.value = progress
                }
            }.onSuccess {
                _message.value = "Saved ${file.name}"
            }.onFailure {
                _message.value = "Download failed: ${it.message}"
            }
            _download.value = null
        }
    }

    fun export(file: VaultFile) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { container.vault.exportToCache(file.id) }
                .onSuccess { _message.value = it.absolutePath }
                .onFailure { _message.value = "Export failed: ${it.message}" }
        }
    }

    fun verify(file: VaultFile) {
        if (_verifying.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _verifying.value = true
            runCatching { container.vault.verify(file.id) }
                .onSuccess { report ->
                    _lastVerify.value = report
                    _message.value = if (report.ok) "Verified ${file.name}" else
                        "Verification failed for ${file.name}"
                }
                .onFailure { _message.value = "Verify error: ${it.message}" }
            _verifying.value = false
        }
    }

    fun delete(file: VaultFile, remote: Boolean = true) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { container.vault.delete(file.id, remote) }
                .onSuccess { _message.value = "Deleted ${file.name}" }
                .onFailure { _message.value = "Delete failed: ${it.message}" }
            runCatching { container.vault.stats() }.onSuccess { _stats.value = it }
        }
    }

    fun toggleFavorite(file: VaultFile) {
        viewModelScope.launch(Dispatchers.IO) {
            container.vault.setFavorite(file.id, !file.isFavorite)
        }
    }

    fun rename(file: VaultFile, newName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { container.vault.rename(file.id, newName) }
                .onFailure { _message.value = "Rename failed: ${it.message}" }
        }
    }

    fun recover() {
        viewModelScope.launch(Dispatchers.IO) {
            _message.value = "Recovering from Telegram…"
            runCatching { container.vault.recoverFromTelegram { _message.value = it } }
                .onSuccess { _message.value = "Recovered $it file(s)" }
                .onFailure { _message.value = "Recovery failed: ${it.message}" }
        }
    }

    fun clearMessage() {
        _message.value = null
    }
}
