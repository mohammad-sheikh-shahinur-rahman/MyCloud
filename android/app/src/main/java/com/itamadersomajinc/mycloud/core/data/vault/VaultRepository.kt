package com.itamadersomajinc.mycloud.core.data.vault

import android.content.Context
import com.itamadersomajinc.mycloud.core.crypto.VaultKeys
import com.itamadersomajinc.mycloud.core.data.db.TeleVaultDatabase
import com.itamadersomajinc.mycloud.core.data.db.OfflineCopyEntity
import com.itamadersomajinc.mycloud.core.data.db.PlaybackHistoryEntity
import com.itamadersomajinc.mycloud.core.data.db.StorageAccountEntity
import com.itamadersomajinc.mycloud.core.data.db.VaultChunkEntity
import com.itamadersomajinc.mycloud.core.data.db.VaultFileEntity
import com.itamadersomajinc.mycloud.core.data.prefs.SettingsRepository
import com.itamadersomajinc.mycloud.core.model.ChunkRef
import com.itamadersomajinc.mycloud.core.model.DownloadProgress
import com.itamadersomajinc.mycloud.core.model.FileKind
import com.itamadersomajinc.mycloud.core.model.StorageChannel
import com.itamadersomajinc.mycloud.core.model.SyncState
import com.itamadersomajinc.mycloud.core.model.UploadProgress
import com.itamadersomajinc.mycloud.core.model.VaultFile
import com.itamadersomajinc.mycloud.core.model.VerifyReport
import com.itamadersomajinc.mycloud.core.native.NativeCore
import com.itamadersomajinc.mycloud.core.telegram.TdLibGateway
import com.itamadersomajinc.mycloud.core.util.Hashes
import com.itamadersomajinc.mycloud.core.util.TvLog
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * The real upload/download engine.
 *
 * Upload path:
 *  1. Split the file into fixed-size chunks (default 20 MB).
 *  2. Seal each chunk natively: zstd (optional) → AES-256-GCM → BLAKE3.
 *  3. Upload each ciphertext chunk as a Telegram document, replying to the
 *     previous chunk so the whole file forms one thread in the storage channel.
 *  4. Send a final metadata message (desktop-compatible JSON) and record the
 *     chunk mapping in Room. The pinned VaultIndex message is refreshed.
 *
 * Download path reverses it, verifying AES-GCM tags and BLAKE3 digests before
 * any plaintext byte is exposed to the caller.
 */
class VaultRepository(
    private val context: Context,
    private val db: TeleVaultDatabase,
    private val keys: VaultKeys,
    private val settings: SettingsRepository,
    private val telegramProvider: () -> TdLibGateway
) {

    private val tag = "VaultRepository"
    private val staging = FileStaging(context)

    /** Created only when a Telegram-backed operation actually needs it. */
    private val telegram: TdLibGateway get() = telegramProvider()

    private fun localVaultDir(): File = File(context.noBackupFilesDir, "localvault").apply { mkdirs() }

    private fun localChunkFile(fileId: String, index: Int): File =
        File(localVaultDir(), "$fileId.$index.tvchunk")

    private suspend fun onDeviceMode(): Boolean = settings.current().localMode

    /** Files with [VaultFile.channelId] == 0 live only on this device. */
    private fun VaultFileEntity.isLocal(): Boolean = channelId == 0L

    val files: Flow<List<VaultFile>> = db.vaultDao().observeFiles().combine(settings.settings) { list, prefs ->
        val visible = when {
            prefs.localMode -> list.filter { it.channelId == 0L }
            prefs.storageChatId != 0L -> list.filter { it.channelId == prefs.storageChatId }
            else -> emptyList()
        }
        visible.map { it.toModel() }
    }

    fun chunksFlow(fileId: String): Flow<List<ChunkRef>> =
        db.vaultDao().observeFile(fileId).combine(settings.settings) { entity, prefs ->
            val visible = entity != null && when {
                prefs.localMode -> entity.channelId == 0L
                prefs.storageChatId != 0L -> entity.channelId == prefs.storageChatId
                else -> false
            }
            if (visible) db.vaultDao().chunks(fileId).map { it.toModel() }
            else emptyList<ChunkRef>()
        }

    // ── CHANNEL ──────────────────────────────────────────────────────────────

    /** Idempotently resolves or initializes the private channel for the current Telegram account. */
    suspend fun ensureChannel(
        forceNew: Boolean = false,
        allowReplacement: Boolean = false,
        onProgress: (String) -> Unit = {}
    ): StorageChannel = withContext(Dispatchers.IO) {
        check(!onDeviceMode()) {
            "Telegram isn't connected. MyCloud is storing files on this device."
        }
        onProgress("CHECKING")
        val userId = telegram.currentUser()?.id ?: error("Telegram account is not ready")
        val accountDao = db.offlineDao()
        val account = accountDao.account(userId)
        if (account != null) {
            val mapped = telegram.findExistingStorageChannel(account.chatId)
            if (mapped == null) {
                if (!allowReplacement) throw StorageChannelUnavailableException(
                    "Your existing MyCloud storage is unavailable. Create replacement storage only after confirming with the user."
                )
            } else {
                telegram.verifyStorageChannel(mapped.id, userId)
                val pinned = telegram.getPinnedIndex(mapped.id)
                val messageId = pinned?.first ?: run {
                    val json = VaultJson.encodeIndex(VaultJson.Index(1L, buildIndexMap(), userId))
                    val sent = telegram.sendText(mapped.id, json)
                    runCatching {
                        telegram.call(org.drinkless.tdlib.TdApi.PinChatMessage(mapped.id, sent.id, true, true))
                    }
                    sent.id
                }
                val ready = StorageChannel(mapped.id, mapped.title, messageId)
                settings.setStorageChannel(ready.chatId, ready.pinnedIndexMessageId)
                accountDao.putAccount(account.copy(chatId = ready.chatId, chatTitle = ready.title, pinnedIndexMessageId = messageId, state = "READY"))
                return@withContext ready
            }
        }

        if (!forceNew) {
            // Reinstall recovery: the pinned index binds the channel to this Telegram user ID.
            telegram.findRegisteredStorageChannel(userId)?.let { (chat, pinned) ->
                telegram.verifyStorageChannel(chat.id, userId)
                val ready = StorageChannel(chat.id, chat.title, pinned.first)
                settings.setStorageChannel(ready.chatId, ready.pinnedIndexMessageId)
                accountDao.putAccount(StorageAccountEntity(userId, ready.chatId, ready.title, ready.pinnedIndexMessageId, System.currentTimeMillis(), "READY"))
                return@withContext ready
            }

            // Upgrade path for a previously saved channel on this installation: accept it
            // only when the signed-in user owns it and it contains a valid vault index.
            val legacyId = settings.current().storageChatId
            val legacy = telegram.findExistingStorageChannel(legacyId)
            if (legacy != null && runCatching { telegram.verifyStorageChannel(legacy.id, userId) }.isSuccess) {
                val oldIndex = telegram.getPinnedIndex(legacy.id)
                if (oldIndex != null && VaultJson.decodeIndex(oldIndex.second) != null) {
                    val messageId = oldIndex.first
                    val ready = StorageChannel(legacy.id, legacy.title, messageId)
                    settings.setStorageChannel(ready.chatId, messageId)
                    accountDao.putAccount(StorageAccountEntity(userId, ready.chatId, ready.title, messageId, System.currentTimeMillis(), "READY"))
                    return@withContext ready
                }
            }
        }

        onProgress("CREATING")
        val index = VaultJson.Index(1L, buildIndexMap(), userId)
        val created = telegram.createStorageChannel("MyCloud Private Storage", VaultJson.encodeIndex(index), userId)
        // Persist both the compatibility settings and account-scoped Room record. If
        // persistence is interrupted, the pinned index owner marker recovers the channel.
        settings.setStorageChannel(created.chatId, created.pinnedIndexMessageId)
        accountDao.putAccount(StorageAccountEntity(userId, created.chatId, created.title, created.pinnedIndexMessageId, System.currentTimeMillis(), "READY"))
        TvLog.i(tag, "private storage initialized")
        created
    }

    class StorageChannelUnavailableException(message: String) : IllegalStateException(message)

    private suspend fun channelId(): Long {
        val userId = telegram.currentUser()?.id ?: error("Telegram account is not ready")
        val account = db.offlineDao().account(userId)
        if (account != null && telegram.findExistingStorageChannel(account.chatId) != null) return account.chatId
        return ensureChannel().chatId
    }

    private suspend fun buildIndexMap(): Map<String, Long> =
        db.vaultDao().allFiles().associate { it.id to it.metadataMessageId }

    /** Rebuilds and re-pins the VaultIndex message (desktop wire format). */
    suspend fun refreshIndex() = withContext(Dispatchers.IO) {
        val prefs = settings.current()
        if (prefs.localMode || prefs.storageChatId == 0L) return@withContext
        val index = VaultJson.Index(1L, buildIndexMap(), telegram.currentUser()?.id ?: 0L)
        val encoded = VaultJson.encodeIndex(index)
        val messageId = if (prefs.pinnedIndexMessageId != 0L) {
            runCatching { telegram.editText(prefs.storageChatId, prefs.pinnedIndexMessageId, encoded) }
                .getOrNull()?.id
        } else {
            runCatching { telegram.sendText(prefs.storageChatId, encoded) }.getOrNull()?.id
        }
        if (messageId != null && messageId != prefs.pinnedIndexMessageId) {
            if (prefs.pinnedIndexMessageId == 0L) {
                runCatching { telegram.call(org.drinkless.tdlib.TdApi.PinChatMessage(prefs.storageChatId, messageId, true, true)) }
            }
            settings.setStorageChannel(prefs.storageChatId, messageId)
        }
    }

    /** Reads the pinned index from Telegram and imports any files missing locally. */
    suspend fun recoverFromTelegram(onProgress: (String) -> Unit = {}): Int = withContext(Dispatchers.IO) {
        val prefs = settings.current()
        if (prefs.localMode) return@withContext 0
        val chatId = if (prefs.storageChatId != 0L) prefs.storageChatId
        else telegram.findExistingStorageChannel(0L)?.id ?: ensureChannel().chatId

        val pinned = telegram.getPinnedIndex(chatId)
        val index = pinned?.second?.let { VaultJson.decodeIndex(it) }
        val known = db.vaultDao().allFiles().associateBy { it.id }
        val candidates = LinkedHashMap<String, Long>()

        index?.files?.forEach { (id, msgId) ->
            if (!known.containsKey(id)) candidates[id] = msgId
        }

        if (candidates.isEmpty()) {
            // No usable index: scan the channel history for metadata messages.
            onProgress("Scanning channel history…")
            var from = 0L
            repeat(50) {
                val page = telegram.chatHistory(chatId, from, 100)
                if (page.isEmpty()) return@repeat
                page.forEach { message ->
                    val text = (message.content as? org.drinkless.tdlib.TdApi.MessageText)?.text?.text
                    if (VaultJson.looksLikeMetadata(text)) {
                        val parsed = VaultJson.decodeFile(text!!)
                        if (parsed != null && !known.containsKey(parsed.file.id)) {
                            candidates[parsed.file.id] = message.id
                        }
                    }
                }
                from = page.last().id
                if (page.size < 100) return@repeat
            }
        }

        var imported = 0
        candidates.forEach { (id, messageId) ->
            onProgress("Importing $id…")
            val message = runCatching { telegram.call(org.drinkless.tdlib.TdApi.GetMessage(chatId, messageId)) }.getOrNull()
                ?: return@forEach
            val text = (message.content as? org.drinkless.tdlib.TdApi.MessageText)?.text?.text
                ?: return@forEach
            val parsed = VaultJson.decodeFile(text) ?: return@forEach
            db.vaultDao().insertComplete(parsed.file.toEntity(chatId), parsed.file.chunks.map { it.toEntity(id) })
            imported++
        }

        if (pinned != null) {
            runCatching { VaultJson.decodeIndex(pinned.second) }.getOrNull()?.let {
                settings.setStorageChannel(chatId, pinned.first)
            }
        } else if (index != null) {
            settings.setStorageChannel(chatId, prefs.pinnedIndexMessageId)
        }
        TvLog.i(tag, "recovered $imported file(s) from Telegram")
        imported
    }

    // ── UPLOAD ───────────────────────────────────────────────────────────────

    suspend fun upload(
        staged: FileStaging.StagedFile,
        source: String = "MANUAL",
        onProgress: (UploadProgress) -> Unit = {}
    ): VaultFile = withContext(Dispatchers.IO) {
        NativeCore.requireLoaded()
        val prefs = settings.current()
        if (prefs.localMode) return@withContext uploadLocal(staged, onProgress)
        val chatId = channelId()

        val sourceFile = staged.file
        val size = sourceFile.length()
        val plainHash = NativeCore.nativeBlake3File(sourceFile.absolutePath)

        // Dedupe only against cloud copies: an on-device-only file still needs
        // its own upload when Telegram is connected.
        db.vaultDao().findCloudByDigest(plainHash, size)?.let { existing ->
            TvLog.i(tag, "dedupe hit for ${existing.name}")
            return@withContext existing.toModel()
        }

        val key = keys.vaultKey()
        val chunkSize = prefs.chunkSizeMb.coerceIn(5, 50) * 1024 * 1024
        val slices = ChunkPlan.slices(size, chunkSize)
        val fileId = Hashes.randomId(8)
        val startedAt = System.currentTimeMillis()

        val chunkRefs = ArrayList<ChunkRef>(slices.size)
        var previousMessageId = 0L
        var bytesDone = 0L
        var anyCompressed = false

        onProgress(UploadProgress(staged.displayName, 0, slices.size, 0, size, UploadProgress.Phase.PREPARING))

        try {
            slices.forEach { slice ->
                val cipherFile = File(staging.chunkDir, "$fileId.${slice.index}.tvchunk")
                val sealed = NativeCore.nativeSealChunk(
                    key,
                    sourceFile.absolutePath,
                    slice.offset,
                    slice.length,
                    cipherFile.absolutePath,
                    prefs.compressUploads,
                    3,
                    prefs.clientSideEncryption
                )
                val info = JSONObject(sealed)
                val compressed = info.optBoolean("compressed", false)
                anyCompressed = anyCompressed || compressed

                onProgress(
                    UploadProgress(
                        staged.displayName, slice.index, slices.size, bytesDone, size,
                        UploadProgress.Phase.UPLOADING
                    )
                )

                val upload = telegram.uploadDocument(
                    chatId = chatId,
                    path = cipherFile.absolutePath,
                    replyToMessageId = previousMessageId,
                    caption = "TV1|$fileId|${slice.index}|${slices.size}|${info.optBoolean("compressed")}",
                    onProgress = { done, _ ->
                        onProgress(
                            UploadProgress(
                                staged.displayName, slice.index, slices.size,
                                bytesDone + done, size, UploadProgress.Phase.UPLOADING
                            )
                        )
                    }
                )
                previousMessageId = upload.messageId
                chunkRefs += ChunkRef(
                    index = slice.index,
                    messageId = upload.messageId,
                    fileId = upload.fileId,
                    size = info.optLong("cipherSize", cipherFile.length()),
                    offset = slice.offset,
                    cipherHash = info.optString("cipherHash"),
                    plainHash = info.optString("plainHash"),
                    channelId = chatId,
                    uploaded = true
                )
                bytesDone += slice.length
                runCatching { cipherFile.delete() }
            }

            val model = VaultFile(
                id = fileId,
                name = staged.displayName,
                size = size,
                hash = plainHash,
                mimeType = staged.mimeType,
                kind = FileKind.fromMime(staged.mimeType, staged.displayName),
                chunks = chunkRefs,
                encrypted = prefs.clientSideEncryption,
                compressed = anyCompressed,
                createdAt = startedAt,
                modifiedAt = sourceFile.lastModified(),
                channelId = chatId
            )

            onProgress(UploadProgress(staged.displayName, slices.size, slices.size, size, size, UploadProgress.Phase.FINALIZING))

            // Metadata message (desktop JSON) — send first to learn its id.
            val metadataMessage = telegram.sendText(chatId, VaultJson.encodeFile(model, 0L))
            val finalFile = model.copy(metadataMessageId = metadataMessage.id)

            db.vaultDao().insertComplete(
                finalFile.toEntity(chatId),
                finalFile.chunks.map { it.toEntity(fileId) }
            )
            runCatching { refreshIndex() }

            onProgress(UploadProgress(staged.displayName, slices.size, slices.size, size, size, UploadProgress.Phase.DONE))
            TvLog.i(tag, "uploaded ${finalFile.name}: ${chunkRefs.size} chunk(s), $size bytes")
            finalFile
        } catch (t: Throwable) {
            runCatching {
                chunkRefs.forEach { ref ->
                    if (ref.messageId != 0L) {
                        runCatching { telegram.deleteMessages(chatId, listOf(ref.messageId)) }
                    }
                }
            }
            onProgress(UploadProgress(staged.displayName, 0, slices.size, bytesDone, size, UploadProgress.Phase.FAILED))
            throw t
        } finally {
            staging.cleanup(sourceFile)
        }
    }

    /**
     * Imports a file into the on-device vault. Chunks are sealed with the same
     * native AES-256-GCM/BLAKE3 pipeline as cloud uploads and stay in the
     * app-private no-backup directory. Nothing is sent to Telegram.
     */
    private suspend fun uploadLocal(
        staged: FileStaging.StagedFile,
        onProgress: (UploadProgress) -> Unit
    ): VaultFile {
        val prefs = settings.current()
        val sourceFile = staged.file
        val size = sourceFile.length()
        val plainHash = NativeCore.nativeBlake3File(sourceFile.absolutePath)

        db.vaultDao().findLocalByDigest(plainHash, size)?.let { existing ->
            TvLog.i(tag, "dedupe hit for ${existing.name}")
            staging.cleanup(sourceFile)
            return existing.toModel()
        }

        val key = keys.vaultKey()
        val chunkSize = prefs.chunkSizeMb.coerceIn(5, 50) * 1024 * 1024
        val slices = ChunkPlan.slices(size, chunkSize)
        val fileId = Hashes.randomId(8)
        val createdAt = System.currentTimeMillis()
        val chunkRefs = ArrayList<ChunkRef>(slices.size)
        var bytesDone = 0L
        var anyCompressed = false

        onProgress(UploadProgress(staged.displayName, 0, slices.size, 0, size, UploadProgress.Phase.PREPARING))
        try {
            slices.forEach { slice ->
                onProgress(
                    UploadProgress(
                        staged.displayName, slice.index, slices.size, bytesDone, size,
                        UploadProgress.Phase.ENCRYPTING
                    )
                )
                val target = localChunkFile(fileId, slice.index)
                val sealed = NativeCore.nativeSealChunk(
                    key,
                    sourceFile.absolutePath,
                    slice.offset,
                    slice.length,
                    target.absolutePath,
                    prefs.compressUploads,
                    3,
                    prefs.clientSideEncryption
                )
                val info = JSONObject(sealed)
                anyCompressed = anyCompressed || info.optBoolean("compressed", false)
                chunkRefs += ChunkRef(
                    index = slice.index,
                    messageId = 0L,
                    fileId = 0,
                    size = info.optLong("cipherSize", target.length()),
                    offset = slice.offset,
                    cipherHash = info.optString("cipherHash"),
                    plainHash = info.optString("plainHash"),
                    channelId = 0L,
                    uploaded = true
                )
                bytesDone += slice.length
            }

            onProgress(UploadProgress(staged.displayName, slices.size, slices.size, size, size, UploadProgress.Phase.FINALIZING))
            val model = VaultFile(
                id = fileId,
                name = staged.displayName,
                size = size,
                hash = plainHash,
                mimeType = staged.mimeType,
                kind = FileKind.fromMime(staged.mimeType, staged.displayName),
                chunks = chunkRefs,
                encrypted = prefs.clientSideEncryption,
                compressed = anyCompressed,
                createdAt = createdAt,
                modifiedAt = sourceFile.lastModified(),
                channelId = 0L,
                syncState = SyncState.LOCAL_ONLY
            )
            db.vaultDao().insertComplete(model.toEntity(0L), model.chunks.map { it.toEntity(fileId) })
            onProgress(UploadProgress(staged.displayName, slices.size, slices.size, size, size, UploadProgress.Phase.DONE))
            TvLog.i(tag, "stored ${model.name} on-device: ${chunkRefs.size} chunk(s), $size bytes")
            return model
        } catch (t: Throwable) {
            chunkRefs.forEach { runCatching { localChunkFile(fileId, it.index).delete() } }
            onProgress(UploadProgress(staged.displayName, 0, slices.size, bytesDone, size, UploadProgress.Phase.FAILED))
            throw t
        } finally {
            staging.cleanup(sourceFile)
        }
    }

    // ── DOWNLOAD ─────────────────────────────────────────────────────────────

    suspend fun download(
        fileId: String,
        destFile: File,
        onProgress: (DownloadProgress) -> Unit = {}
    ): File = withContext(Dispatchers.IO) {
        NativeCore.requireLoaded()
        val entity = db.vaultDao().getFile(fileId) ?: error("Unknown vault file: $fileId")
        val chunks = db.vaultDao().chunks(fileId).sortedBy { it.chunkIndex }
        if (chunks.isEmpty()) error("File has no chunks: ${entity.name}")

        if (entity.isLocal()) return@withContext downloadLocal(entity, chunks, destFile, onProgress)

        val key = keys.vaultKey()
        val tmp = File(destFile.parentFile, destFile.name + ".part")
        tmp.parentFile?.mkdirs()
        try {
            FileOutputStream(tmp).use { out ->
                chunks.forEachIndexed { i, chunk ->
                    onProgress(
                        DownloadProgress(
                            entity.name, i, chunks.size, chunk.offset, entity.size,
                            UploadProgress.Phase.UPLOADING
                        )
                    )
                    val localPath = telegram.downloadFile(
                        chunk.telegramFileId,
                        onProgress = { done, total ->
                            onProgress(
                                DownloadProgress(
                                    entity.name, i, chunks.size, chunk.offset + done.coerceAtMost(total),
                                    entity.size, UploadProgress.Phase.UPLOADING
                                )
                            )
                        }
                    )
                    val cipherFile = File(localPath)
                    val written = NativeCore.nativeOpenChunkBytes(
                        key,
                        cipherFile.absolutePath,
                        chunk.plainHash,
                        entity.encrypted
                    )
                    out.write(written)
                }
            }
            val fileDigest = NativeCore.nativeBlake3File(tmp.absolutePath)
            if (!Hashes.matches(fileDigest, entity.hash)) {
                error("Downloaded file failed its integrity check")
            }
            if (destFile.exists()) destFile.delete()
            if (!tmp.renameTo(destFile)) {
                tmp.copyTo(destFile, overwrite = true)
                tmp.delete()
            }
            onProgress(
                DownloadProgress(entity.name, chunks.size, chunks.size, entity.size, entity.size, UploadProgress.Phase.DONE)
            )
            destFile
        } catch (t: Throwable) {
            runCatching { tmp.delete() }
            onProgress(
                DownloadProgress(entity.name, 0, chunks.size, 0L, entity.size, UploadProgress.Phase.FAILED)
            )
            throw t
        }
    }

    /** Decrypts an on-device vault file to [destFile] and verifies every chunk. */
    private suspend fun downloadLocal(
        entity: VaultFileEntity,
        chunks: List<VaultChunkEntity>,
        destFile: File,
        onProgress: (DownloadProgress) -> Unit
    ): File {
        val key = keys.vaultKey()
        val tmp = File(destFile.parentFile, destFile.name + ".part")
        tmp.parentFile?.mkdirs()
        try {
            FileOutputStream(tmp).use { out ->
                chunks.forEachIndexed { i, chunk ->
                    onProgress(
                        DownloadProgress(
                            entity.name, i, chunks.size, chunk.offset, entity.size,
                            UploadProgress.Phase.PREPARING
                        )
                    )
                    val cipher = localChunkFile(entity.id, chunk.chunkIndex)
                    if (!cipher.isFile) error("On-device chunk ${chunk.chunkIndex} is missing")
                    NativeCore.nativeOpenChunk(
                        key,
                        cipher.absolutePath,
                        chunk.plainHash,
                        tmp.absolutePath,
                        chunk.offset,
                        entity.encrypted
                    )
                }
            }
            val fileDigest = NativeCore.nativeBlake3File(tmp.absolutePath)
            if (!Hashes.matches(fileDigest, entity.hash)) {
                error("On-device file failed its integrity check")
            }
            if (destFile.exists()) destFile.delete()
            if (!tmp.renameTo(destFile)) {
                tmp.copyTo(destFile, overwrite = true)
                tmp.delete()
            }
            onProgress(
                DownloadProgress(entity.name, chunks.size, chunks.size, entity.size, entity.size, UploadProgress.Phase.DONE)
            )
            return destFile
        } catch (t: Throwable) {
            runCatching { tmp.delete() }
            onProgress(
                DownloadProgress(entity.name, 0, chunks.size, 0L, entity.size, UploadProgress.Phase.FAILED)
            )
            throw t
        }
    }

    /**
     * Downloads and verifies a complete plaintext copy into app-private storage.
     * The remote Telegram messages are never modified by this operation.
     */
    suspend fun makeAvailableOffline(
        fileId: String,
        onProgress: (DownloadProgress) -> Unit = {}
    ): OfflineCopyEntity = withContext(Dispatchers.IO) {
        val entity = db.vaultDao().getFile(fileId) ?: error("Unknown vault file")
        val dao = db.offlineDao()
        dao.offline(fileId)?.let { existing ->
            val local = File(existing.localPath)
            if (local.isFile && NativeCore.nativeBlake3File(local.absolutePath) == entity.hash) {
                return@withContext existing
            }
            runCatching { local.delete() }
            dao.removeOffline(fileId)
        }
        val offlineDir = File(context.noBackupFilesDir, "offline").apply { mkdirs() }
        val target = File(offlineDir, "$fileId.media")
        download(fileId, target, onProgress)
        val digest = NativeCore.nativeBlake3File(target.absolutePath)
        check(Hashes.matches(digest, entity.hash)) { "Downloaded file failed its integrity check" }
        OfflineCopyEntity(
            fileId = fileId,
            localPath = target.absolutePath,
            byteSize = target.length(),
            blake3 = digest,
            downloadedAt = System.currentTimeMillis()
        ).also { copy ->
            dao.putOffline(copy)
            val limit = settings.current().offlineCacheLimitGb.toLong() * 1024L * 1024L * 1024L
            pruneOfflineCache(limit, keepFileId = fileId)
        }
    }

    suspend fun pruneOfflineCache(maxBytes: Long, keepFileId: String? = null) = withContext(Dispatchers.IO) {
        val dao = db.offlineDao()
        val copies = dao.observeOffline().first()
        var total = copies.sumOf { it.byteSize }
        copies.asSequence()
            .filter { it.fileId != keepFileId }
            .sortedWith(compareBy<OfflineCopyEntity> { it.lastPlayedAt }.thenBy { it.downloadedAt })
            .forEach { old ->
                if (total > maxBytes) {
                    File(old.localPath).delete()
                    dao.removeOffline(old.fileId)
                    total -= old.byteSize
                }
            }
    }

    suspend fun offlineCopy(fileId: String): OfflineCopyEntity? = db.offlineDao().offline(fileId)

    val offlineCopies: Flow<List<OfflineCopyEntity>> = db.offlineDao().observeOffline()

    suspend fun removeOfflineCopy(fileId: String) = withContext(Dispatchers.IO) {
        db.offlineDao().offline(fileId)?.let { copy ->
            val local = File(copy.localPath)
            if (local.canonicalFile.parentFile == File(context.noBackupFilesDir, "offline").canonicalFile) {
                local.delete()
            }
            db.offlineDao().removeOffline(fileId)
        }
    }

    suspend fun recordPlayback(fileId: String, positionMs: Long, durationMs: Long) {
        val dao = db.offlineDao()
        val old = dao.history(fileId)
        val now = System.currentTimeMillis()
        dao.putHistory(
            PlaybackHistoryEntity(
                fileId = fileId,
                playedAt = now,
                positionMs = positionMs.coerceAtLeast(0L),
                durationMs = durationMs.coerceAtLeast(0L),
                playCount = (old?.playCount ?: 0) + if (old == null || positionMs == 0L) 1 else 0
            )
        )
        dao.offline(fileId)?.let { dao.putOffline(it.copy(lastPlayedAt = now, resumePositionMs = positionMs.coerceAtLeast(0L))) }
    }

    suspend fun playbackPosition(fileId: String): Long =
        db.offlineDao().offline(fileId)?.resumePositionMs ?: db.offlineDao().history(fileId)?.positionMs ?: 0L

    /**
     * The compressed flag is not persisted per chunk: the native opener detects
     * a zstd frame after decryption, which is unambiguous for our writer.
     */

    // ── VERIFY / DELETE ──────────────────────────────────────────────────────

    suspend fun verify(fileId: String, onProgress: (String) -> Unit = {}): VerifyReport = withContext(Dispatchers.IO) {
        NativeCore.requireLoaded()
        val entity = db.vaultDao().getFile(fileId) ?: error("Unknown vault file: $fileId")
        val chunks = db.vaultDao().chunks(fileId).sortedBy { it.chunkIndex }
        var failed = 0
        val details = ArrayList<String>()
        val key = keys.vaultKey()

        if (entity.isLocal()) {
            chunks.forEach { chunk ->
                onProgress("Verifying chunk ${chunk.chunkIndex + 1}/${chunks.size}")
                val cipher = localChunkFile(entity.id, chunk.chunkIndex)
                val digest = if (cipher.isFile) {
                    runCatching { NativeCore.nativeBlake3File(cipher.absolutePath) }.getOrNull()
                } else null
                if (digest == null || !Hashes.matches(digest, chunk.cipherHash)) {
                    failed++
                    details += "chunk ${chunk.chunkIndex}: hash mismatch or file missing"
                }
            }
            return@withContext VerifyReport(fileId, entity.name, chunks.size, failed, failed == 0, details)
        }

        chunks.forEach { chunk ->
            onProgress("Verifying chunk ${chunk.chunkIndex + 1}/${chunks.size}")
            val localPath = runCatching { telegram.downloadFile(chunk.telegramFileId) }.getOrNull()
            if (localPath == null) {
                failed++
                details += "chunk ${chunk.chunkIndex}: download failed"
                return@forEach
            }
            val digest = runCatching { NativeCore.nativeBlake3File(localPath) }.getOrNull()
            if (digest == null || !Hashes.matches(digest, chunk.cipherHash)) {
                failed++
                details += "chunk ${chunk.chunkIndex}: hash mismatch"
                return@forEach
            }
        }
        VerifyReport(fileId, entity.name, chunks.size, failed, failed == 0, details)
    }

    suspend fun delete(fileId: String, deleteRemote: Boolean = true) = withContext(Dispatchers.IO) {
        val entity = db.vaultDao().getFile(fileId) ?: return@withContext
        val chunks = db.vaultDao().chunks(fileId)
        if (entity.isLocal()) {
            chunks.forEach { runCatching { localChunkFile(fileId, it.chunkIndex).delete() } }
            db.offlineDao().offline(fileId)?.let { copy ->
                runCatching { File(copy.localPath).delete() }
                db.offlineDao().removeOffline(fileId)
            }
            db.vaultDao().deleteFile(fileId)
            return@withContext
        }
        if (deleteRemote && entity.channelId != 0L) {
            chunks.map { it.messageId }.filter { it != 0L }.chunked(100).forEach { ids ->
                runCatching { telegram.deleteMessages(entity.channelId, ids) }
            }
            if (entity.metadataMessageId != 0L) {
                runCatching { telegram.deleteMessages(entity.channelId, listOf(entity.metadataMessageId)) }
            }
        }
        db.vaultDao().deleteFile(fileId)
        runCatching { refreshIndex() }
    }

    suspend fun setFavorite(fileId: String, favorite: Boolean) = db.vaultDao().setFavorite(fileId, favorite)

    suspend fun moveToTrash(fileId: String, trashed: Boolean) =
        db.vaultDao().setTrashed(fileId, trashed, System.currentTimeMillis())

    suspend fun rename(fileId: String, newName: String) = withContext(Dispatchers.IO) {
        val entity = db.vaultDao().getFile(fileId) ?: return@withContext
        val updated = entity.copy(name = newName, modifiedAt = System.currentTimeMillis())
        db.vaultDao().upsertFile(updated)
    }

    /** Exports a decrypted copy into app cache for sharing (no plaintext persisted long-term). */
    suspend fun exportToCache(fileId: String): File = withContext(Dispatchers.IO) {
        val entity = db.vaultDao().getFile(fileId) ?: error("Unknown vault file")
        val outDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val target = File(outDir, entity.name)
        download(fileId, target)
        target
    }

    suspend fun stats(): com.itamadersomajinc.mycloud.core.model.VaultStats = withContext(Dispatchers.IO) {
        val all = db.vaultDao().allFiles()
        com.itamadersomajinc.mycloud.core.model.VaultStats(
            files = all.size,
            photos = all.count { it.kind == FileKind.PHOTO.name },
            videos = all.count { it.kind == FileKind.VIDEO.name },
            bytes = all.sumOf { it.size },
            chunks = all.sumOf { it.totalChunks },
            lastSyncAt = settings.current().lastBackupAt
        )
    }
}

private fun VaultFileEntity.toModel(): VaultFile = VaultFile(
    id = id,
    name = name,
    size = size,
    hash = hash,
    mimeType = mimeType,
    kind = runCatching { FileKind.valueOf(kind) }.getOrDefault(FileKind.OTHER),
    encrypted = encrypted,
    compressed = compressed,
    createdAt = createdAt,
    modifiedAt = modifiedAt,
    metadataMessageId = metadataMessageId,
    totalChunks = totalChunks,
    channelId = channelId,
    isFavorite = isFavorite,
    isTrashed = isTrashed,
    trashedAt = trashedAt,
    syncState = runCatching { SyncState.valueOf(syncState) }.getOrDefault(SyncState.SYNCED),
    localPreviewPath = localPreviewPath,
    localSize = localSize
)

private fun ChunkRef.toEntity(ownerId: String): VaultChunkEntity = VaultChunkEntity(
    fileId = ownerId,
    chunkIndex = index,
    messageId = messageId,
    telegramFileId = fileId,
    size = size,
    offset = offset,
    cipherHash = cipherHash,
    plainHash = plainHash,
    channelId = channelId,
    uploaded = uploaded
)

private fun VaultChunkEntity.toModel(): ChunkRef = ChunkRef(
    index = chunkIndex,
    messageId = messageId,
    fileId = telegramFileId,
    size = size,
    offset = offset,
    cipherHash = cipherHash,
    plainHash = plainHash,
    channelId = channelId,
    uploaded = uploaded
)

private fun VaultFile.toEntity(channelId: Long): VaultFileEntity = VaultFileEntity(
    id = id,
    name = name,
    size = size,
    hash = hash,
    mimeType = mimeType,
    kind = kind.name,
    encrypted = encrypted,
    compressed = compressed,
    createdAt = createdAt,
    modifiedAt = modifiedAt,
    metadataMessageId = metadataMessageId,
    totalChunks = chunks.size,
    channelId = if (channelId != 0L) channelId else this.channelId,
    isFavorite = isFavorite,
    isTrashed = isTrashed,
    trashedAt = trashedAt,
    syncState = syncState.name,
    localPreviewPath = localPreviewPath,
    localSize = localSize
)
