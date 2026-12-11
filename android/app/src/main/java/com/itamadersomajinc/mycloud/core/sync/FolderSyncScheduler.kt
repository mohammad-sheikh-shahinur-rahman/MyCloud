package com.itamadersomajinc.mycloud.core.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.itamadersomajinc.mycloud.core.data.db.SyncFolderEntity
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

object FolderSyncScheduler {
    fun sync(context: Context, folder: SyncFolderEntity) {
        val manager = WorkManager.getInstance(context)
        val name = uniqueName(folder.treeUri)
        if (!folder.enabled || !folder.automatic || folder.mode == "MANUAL") {
            manager.cancelUniqueWork(name)
            return
        }
        val request = PeriodicWorkRequestBuilder<FolderSyncWorker>(6, TimeUnit.HOURS)
            .setInputData(workDataOf(FolderSyncWorker.KEY_TREE_URI to folder.treeUri))
            .setConstraints(constraints(folder))
            .addTag(FolderSyncWorker.TAG)
            .build()
        manager.enqueueUniquePeriodicWork(name, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    fun runNow(context: Context, folder: SyncFolderEntity) {
        val request = OneTimeWorkRequestBuilder<FolderSyncWorker>()
            .setInputData(workDataOf(FolderSyncWorker.KEY_TREE_URI to folder.treeUri, FolderSyncWorker.KEY_MANUAL to true))
            .setConstraints(constraints(folder))
            .addTag(FolderSyncWorker.TAG)
            .build()
        WorkManager.getInstance(context).enqueue(request)
    }

    fun remove(context: Context, treeUri: String) {
        WorkManager.getInstance(context).cancelUniqueWork(uniqueName(treeUri))
    }

    private fun constraints(folder: SyncFolderEntity) = Constraints.Builder()
        .setRequiredNetworkType(if (folder.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
        .setRequiresCharging(folder.chargingOnly)
        .build()

    private fun uniqueName(uri: String): String {
        val hash = MessageDigest.getInstance("SHA-256").digest(uri.toByteArray()).take(12).joinToString("") { "%02x".format(it) }
        return "mycloud-folder-$hash"
    }
}
