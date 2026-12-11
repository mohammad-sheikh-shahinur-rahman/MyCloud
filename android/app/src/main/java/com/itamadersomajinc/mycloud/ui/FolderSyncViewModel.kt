package com.itamadersomajinc.mycloud.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.itamadersomajinc.mycloud.core.AppContainer
import com.itamadersomajinc.mycloud.core.data.db.SyncFolderEntity
import com.itamadersomajinc.mycloud.core.sync.FolderSyncScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class FolderSyncViewModel(private val container: AppContainer) : ViewModel() {
    val folders = container.database.offlineDao().observeFolders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun addFolder(uri: Uri, displayName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            container.database.offlineDao().putFolder(
                container.database.offlineDao().folder(uri.toString())
                    ?: SyncFolderEntity(uri.toString(), displayName)
            )
            container.database.offlineDao().folder(uri.toString())?.let {
                FolderSyncScheduler.sync(container.appContext, it)
            }
        }
    }

    fun update(folder: SyncFolderEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            container.database.offlineDao().putFolder(folder)
            FolderSyncScheduler.sync(container.appContext, folder)
        }
    }

    fun syncNow(folder: SyncFolderEntity) = FolderSyncScheduler.runNow(container.appContext, folder)

    fun selectAll() {
        viewModelScope.launch(Dispatchers.IO) {
            container.database.offlineDao().observeFolders().first().forEach { folder ->
                val enabled = folder.copy(enabled = true)
                container.database.offlineDao().putFolder(enabled)
                FolderSyncScheduler.sync(container.appContext, enabled)
            }
        }
    }

    fun deselectAll() {
        viewModelScope.launch(Dispatchers.IO) {
            container.database.offlineDao().observeFolders().first().forEach { folder ->
                val disabled = folder.copy(enabled = false)
                container.database.offlineDao().putFolder(disabled)
                FolderSyncScheduler.sync(container.appContext, disabled)
            }
        }
    }

    fun remove(folder: SyncFolderEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            FolderSyncScheduler.remove(container.appContext, folder.treeUri)
            runCatching {
                container.appContext.contentResolver.releasePersistableUriPermission(
                    Uri.parse(folder.treeUri),
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            container.database.offlineDao().removeFolder(folder.treeUri)
        }
    }
}
