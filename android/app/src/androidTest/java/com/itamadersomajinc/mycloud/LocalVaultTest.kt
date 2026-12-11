package com.itamadersomajinc.mycloud

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.itamadersomajinc.mycloud.core.crypto.VaultKeys
import com.itamadersomajinc.mycloud.core.data.db.TeleVaultDatabase
import com.itamadersomajinc.mycloud.core.data.prefs.SettingsRepository
import com.itamadersomajinc.mycloud.core.data.vault.VaultRepository
import com.itamadersomajinc.mycloud.core.model.SyncState
import com.itamadersomajinc.mycloud.core.native.NativeCore
import java.io.File
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * End-to-end test of the no-Telegram path: real native sealing, Room rows and
 * app-private files. The injected provider fails if anything attempts to touch
 * TDLib, which proves on-device mode never does.
 */
@RunWith(AndroidJUnit4::class)
class LocalVaultTest {

    private lateinit var context: android.content.Context
    private lateinit var db: TeleVaultDatabase
    private lateinit var settings: SettingsRepository
    private lateinit var repo: VaultRepository

    @Before
    fun setUp(): Unit = runBlocking {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        assertTrue("native core failed: ${NativeCore.loadError}", NativeCore.isLoaded)
        db = Room.inMemoryDatabaseBuilder(context, TeleVaultDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        settings = SettingsRepository(context)
        settings.setLocalMode(true)
        repo = VaultRepository(context, db, VaultKeys(context), settings) {
            error("Telegram must not be used in on-device mode")
        }
    }

    @After
    fun tearDown(): Unit = runBlocking {
        runCatching { settings.setLocalMode(false) }
        runCatching { db.close() }
    }

    @Test
    fun importPlayVerifyAndDeleteWithoutTelegram(): Unit = runBlocking {
        val plain = Random(System.nanoTime()).nextBytes(384 * 1024)
        val source = File(context.cacheDir, "local-vault-source.bin").apply { writeBytes(plain) }
        val restored = File(context.cacheDir, "local-vault-restored.bin")

        val stored = repo.upload(com.itamadersomajinc.mycloud.core.data.vault.FileStaging(context).stagePath(source.absolutePath))
        assertEquals(SyncState.LOCAL_ONLY, stored.syncState)
        assertEquals(0L, stored.channelId)
        assertEquals(1, stored.chunks.size)

        repo.download(stored.id, restored)
        assertArrayEquals(plain, restored.readBytes())

        val copy = repo.makeAvailableOffline(stored.id)
        assertTrue(File(copy.localPath).isFile)
        assertEquals(stored.hash, copy.blake3)

        val report = repo.verify(stored.id)
        assertTrue(report.ok)
        assertEquals(1, report.chunksChecked)

        val chunkCount = db.vaultDao().chunks(stored.id).size
        assertEquals(1, chunkCount)

        repo.delete(stored.id)
        assertEquals(null, db.vaultDao().getFile(stored.id))
        assertFalse(File(copy.localPath).isFile)

        source.delete()
        restored.delete()
    }
}
