package com.itamadersomajinc.mycloud

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import com.itamadersomajinc.mycloud.core.AppContainer
import com.itamadersomajinc.mycloud.core.native.NativeCore
import com.itamadersomajinc.mycloud.core.sync.BackupScheduler
import com.itamadersomajinc.mycloud.core.sync.FolderSyncScheduler
import com.itamadersomajinc.mycloud.core.util.TvLog
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first

class TeleVaultApp : Application(), ImageLoaderFactory {

    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        createNotificationChannels()

        appScope.launch {
            runCatching {
                NativeCore.requireLoaded()
                NativeCore.nativeInit(File(filesDir, "native").apply { mkdirs() }.absolutePath)
                val info = NativeCore.nativeSelfTest()
                TvLog.i("TeleVaultApp", "native self-test: $info")
            }.onFailure { TvLog.e("TeleVaultApp", "native init failed", it) }

            runCatching {
                val settings = container.settings.current()
                if (settings.autoBackupEnabled) BackupScheduler.schedulePeriodic(this@TeleVaultApp, settings)
                else BackupScheduler.cancel(this@TeleVaultApp)
                container.database.offlineDao().observeFolders().first().forEach { FolderSyncScheduler.sync(this@TeleVaultApp, it) }
            }.onFailure { TvLog.w("TeleVaultApp", "backup scheduling failed", it) }
        }
    }

    private fun createNotificationChannels() {        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_TRANSFERS,
                "Transfers",
                NotificationManager.IMPORTANCE_LOW
            ).apply { description = "Upload and download progress" }
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_BACKUP,
                "Backups",
                NotificationManager.IMPORTANCE_LOW
            ).apply { description = "Background photo and video backup" }
        )
    }

    companion object {
        const val CHANNEL_TRANSFERS = "televault.transfers"
        const val CHANNEL_BACKUP = "televault.backup"
    }

    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .components { add(VideoFrameDecoder.Factory()) }
            .crossfade(true)
            .build()
}
