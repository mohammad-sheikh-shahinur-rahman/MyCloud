package com.itamadersomajinc.mycloud.core.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.itamadersomajinc.mycloud.core.data.prefs.SettingsRepository
import java.util.concurrent.TimeUnit

object BackupScheduler {

    const val WORK_PERIODIC_BACKUP = "televault.backup.periodic"

    fun schedulePeriodic(context: Context, settings: SettingsRepository.Settings) {
        val constraints = constraints(settings)
        val request = PeriodicWorkRequestBuilder<BackupWorker>(6, TimeUnit.HOURS)
            .setConstraints(constraints)
            .setInputData(workDataOf(BackupWorker.KEY_SOURCE to "AUTO"))
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_PERIODIC_BACKUP,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_PERIODIC_BACKUP)
    }

    fun runNow(context: Context, settings: SettingsRepository.Settings, source: String = "MANUAL") {
        val request = OneTimeWorkRequestBuilder<BackupWorker>()
            .setConstraints(constraints(settings))
            .setInputData(workDataOf(BackupWorker.KEY_SOURCE to source))
            .addTag(BackupWorker.TAG)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "televault.backup.once",
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    fun constraints(settings: SettingsRepository.Settings): Constraints =
        Constraints.Builder()
            .setRequiredNetworkType(
                if (settings.wifiOnlyBackup) NetworkType.UNMETERED else NetworkType.CONNECTED
            )
            .setRequiresCharging(settings.chargeOnlyBackup)
            .build()
}
