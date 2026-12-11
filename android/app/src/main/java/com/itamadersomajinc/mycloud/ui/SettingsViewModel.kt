package com.itamadersomajinc.mycloud.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.itamadersomajinc.mycloud.core.AppContainer
import com.itamadersomajinc.mycloud.core.data.prefs.SettingsRepository
import com.itamadersomajinc.mycloud.core.native.NativeCore
import com.itamadersomajinc.mycloud.core.sync.BackupScheduler
import com.itamadersomajinc.mycloud.core.telegram.AuthState
import com.itamadersomajinc.mycloud.core.util.TvLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONObject

class SettingsViewModel(private val container: AppContainer) : ViewModel() {

    val settings: StateFlow<SettingsRepository.Settings> = container.settings.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, SettingsRepository.Settings())

    private val _nativeInfo = MutableStateFlow<JSONObject?>(null)
    val nativeInfo: StateFlow<JSONObject?> = _nativeInfo.asStateFlow()

    private val _selfTest = MutableStateFlow<String?>(null)
    val selfTest: StateFlow<String?> = _selfTest.asStateFlow()

    private val _channelInfo = MutableStateFlow<String?>(null)
    val channelInfo: StateFlow<String?> = _channelInfo.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    val backupHistory: StateFlow<List<com.itamadersomajinc.mycloud.core.data.db.BackupHistoryEntity>> =
        container.database.backupDao().observeHistory()
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        loadDiagnostics()
    }

    fun loadDiagnostics() {
        viewModelScope.launch(Dispatchers.IO) {
            _nativeInfo.value = runCatching { JSONObject(NativeCore.nativeInfo()) }.getOrNull()
        }
    }

    fun runSelfTest() {
        viewModelScope.launch(Dispatchers.IO) {
            _selfTest.value = runCatching { NativeCore.nativeSelfTest() }
                .getOrElse { "self-test failed: ${it.message}" }
        }
    }

    fun prepareChannel() {
        viewModelScope.launch(Dispatchers.IO) {
            _message.value = "Preparing storage channel…"
            runCatching {
                val gateway = container.telegram()
                gateway.awaitReady(45_000)
                if (gateway.auth.value !is AuthState.Ready) error("Telegram session is not authorized")
                container.vault.ensureChannel()
            }.onSuccess {
                _channelInfo.value = "Channel ${it.chatId} ready"
                _message.value = "Storage channel ready"
            }.onFailure { _message.value = "Failed: ${it.message}" }
        }
    }

    fun recoverFromTelegram() {
        viewModelScope.launch(Dispatchers.IO) {
            _message.value = "Recovering…"
            runCatching { container.vault.recoverFromTelegram { _message.value = it } }
                .onSuccess { _message.value = "Recovered $it file(s)" }
                .onFailure { _message.value = "Recovery failed: ${it.message}" }
        }
    }

    fun setWifiOnly(value: Boolean) = update { setWifiOnlyBackup(value) }
    fun setChargeOnly(value: Boolean) = update { setChargeOnlyBackup(value) }
    fun setBackupVideos(value: Boolean) = update { setBackupVideos(value) }
    fun setAutoBackup(value: Boolean, context: Context) {
        viewModelScope.launch {
            container.settings.setAutoBackupEnabled(value)
            val prefs = container.settings.current()
            if (value) BackupScheduler.schedulePeriodic(context, prefs) else BackupScheduler.cancel(context)
        }
    }

    fun setClientSideEncryption(value: Boolean) = update { setClientSideEncryption(value) }
    fun setCompressUploads(value: Boolean) = update { setCompressUploads(value) }
    fun setChunkSizeMb(value: Int) = update { setChunkSizeMb(value) }
    fun setBiometricLock(value: Boolean) = update { setBiometricLock(value) }
    fun setAutoLockMinutes(value: Int) = update { setAutoLockMinutes(value) }
    fun setOfflineCacheLimitGb(value: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            container.settings.setOfflineCacheLimitGb(value)
            container.vault.pruneOfflineCache(value.coerceIn(1, 200).toLong() * 1024L * 1024L * 1024L)
        }
    }
    fun setAiIndexing(value: Boolean) = update { setAiIndexing(value) }
    fun setOcr(value: Boolean) = update { setOcrEnabled(value) }
    fun setBanglaOcr(value: Boolean) = update { setBanglaOcrEnabled(value) }
    fun setLabels(value: Boolean) = update { setLabelCategories(value) }
    fun setDuplicates(value: Boolean) = update { setDuplicateDetection(value) }
    fun setFaces(value: Boolean) = update { setFaceClustering(value) }
    fun setChannelTitle(value: String) = update { setChannelTitle(value) }

    fun runBackupNow(context: Context) {
        viewModelScope.launch {
            val prefs = container.settings.current()
            BackupScheduler.runNow(context, prefs, "MANUAL")
            _message.value = "Backup started"
        }
    }

    fun clearCaches() {
        viewModelScope.launch(Dispatchers.IO) {
            val work = container.staging.workDir
            var freed = 0L
            work.listFiles()?.forEach { file ->
                freed += file.length()
                runCatching { file.delete() }
            }
            val exports = java.io.File(container.appContext.cacheDir, "exports")
            exports.listFiles()?.forEach { file ->
                freed += file.length()
                runCatching { file.delete() }
            }
            TvLog.i("SettingsViewModel", "cleared $freed bytes of cache")
            _message.value = "Cleared ${freed / 1024 / 1024} MB of temporary files"
        }
    }

    fun clearMessage() {
        _message.value = null
    }

    private fun update(block: suspend SettingsRepository.() -> Unit) {
        viewModelScope.launch { runCatching { container.settings.block() } }
    }
}
