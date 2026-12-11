package com.itamadersomajinc.mycloud.core.telegram

import android.content.Context
import android.os.Build
import com.itamadersomajinc.mycloud.BuildConfig
import com.itamadersomajinc.mycloud.core.crypto.VaultKeys
import com.itamadersomajinc.mycloud.core.data.prefs.SettingsRepository
import com.itamadersomajinc.mycloud.core.model.StorageChannel
import com.itamadersomajinc.mycloud.core.util.Format
import com.itamadersomajinc.mycloud.core.util.TvLog
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import kotlin.coroutines.resume

/**
 * Real Telegram transport built on the official TDLib JNI binding.
 *
 * No part of this class simulates authentication: every step maps 1:1 to a
 * TDLib `Function` and the authorization state machine reported by Telegram.
 * Secrets (phone number, OTP, 2FA password) are forwarded once and never logged.
 */
class TdLibGateway(
    private val context: Context,
    private val vaultKeys: VaultKeys,
    private val settings: SettingsRepository
) {

    private val tag = "TdLibGateway"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _auth = MutableStateFlow<AuthState>(AuthState.Initializing)
    val auth: StateFlow<AuthState> = _auth.asStateFlow()

    private val uploadListeners = ConcurrentHashMap<String, (Long, Long) -> Unit>()
    private val downloadListeners = ConcurrentHashMap<Int, (Long, Long) -> Unit>()

    @Volatile
    private var pendingCodeInfo: TdApi.AuthenticationCodeInfo? = null

    @Volatile
    private var me: TdApi.User? = null

    private val client: Client = Client.create(
        Client.ResultHandler { obj -> onUpdate(obj) },
        Client.ExceptionHandler { e -> TvLog.e(tag, "TDLib update exception", e) },
        Client.ExceptionHandler { e -> TvLog.e(tag, "TDLib default exception", e) }
    )

    val filesDir: File = File(context.filesDir, "tdlib/files").apply { mkdirs() }

    private val databaseDir: File = File(context.filesDir, "tdlib/db").apply { mkdirs() }

    // ── RAW CALLS ────────────────────────────────────────────────────────────

    suspend fun <T : TdApi.Object> send(function: TdApi.Function<T>, timeoutMs: Long = 60_000): T {
        return withContext(Dispatchers.IO) {
            withTimeout(timeoutMs) {
                suspendCancellableCoroutine { cont ->
                    try {
                        client.send(function) { result ->
                            if (cont.isActive) cont.resume(result as T)
                        }
                    } catch (t: Throwable) {
                        if (cont.isActive) cont.cancel(t)
                    }
                }
            }
        }
    }

    /** Sends and throws on TDLib error objects. */
    suspend fun <T : TdApi.Object> call(function: TdApi.Function<T>, timeoutMs: Long = 60_000): T {
        val result = send(function, timeoutMs)
        if (result is TdApi.Error) {
            throw TelegramException(result.code, result.message)
        }
        @Suppress("UNCHECKED_CAST")
        return result as T
    }

    class TelegramException(val code: Int, message: String) : Exception("Telegram error $code: $message")

    // ── AUTHORIZATION ────────────────────────────────────────────────────────

    private fun onUpdate(obj: TdApi.Object) {
        when (obj) {
            is TdApi.UpdateAuthorizationState -> handleAuthState(obj.authorizationState)
            is TdApi.UpdateConnectionState -> {
                if (obj.state is TdApi.ConnectionStateWaitingForNetwork &&
                    _auth.value is AuthState.Ready
                ) {
                    // Keep Ready; connectivity is reported by the transfer layer.
                }
            }
            is TdApi.UpdateFile -> handleFileProgress(obj.file)
            is TdApi.UpdateMessageSendSucceeded -> uploadDone(obj.oldMessageId)
            is TdApi.UpdateMessageSendFailed -> {
                TvLog.w(tag, "send failed for ${obj.oldMessageId}: ${obj.error.message}")
            }
            else -> Unit
        }
    }

    private fun handleAuthState(state: TdApi.AuthorizationState) {
        scope.launch { runCatching { applyAuthState(state) }.onFailure { TvLog.e(tag, "auth state", it) } }
    }

    private suspend fun applyAuthState(state: TdApi.AuthorizationState) {
        when (state) {
            is TdApi.AuthorizationStateWaitTdlibParameters -> {
                _auth.value = AuthState.Initializing
                setTdlibParameters()
            }
            is TdApi.AuthorizationStateWaitPhoneNumber -> _auth.value = AuthState.WaitingForPhone
            is TdApi.AuthorizationStateWaitCode -> {
                pendingCodeInfo = state.codeInfo
                val codeType = state.codeInfo?.type
                _auth.value = AuthState.WaitingForCode(
                    phoneMasked = Format.phoneMasked(state.codeInfo?.phoneNumber ?: ""),
                    deliveryMethod = formatCodeDelivery(codeType),
                    codeLength = codeLengthFor(codeType),
                    nextType = formatCodeTypeLabel(state.codeInfo?.nextType),
                    timeoutSeconds = state.codeInfo?.timeout ?: 0
                )
            }
            is TdApi.AuthorizationStateWaitPassword -> _auth.value = AuthState.WaitingForPassword(
                hint = state.passwordHint?.takeIf { it.isNotBlank() },
                hasRecoveryEmail = state.hasRecoveryEmailAddress
            )
            is TdApi.AuthorizationStateWaitEmailAddress -> _auth.value = AuthState.WaitingForEmail
            is TdApi.AuthorizationStateWaitEmailCode -> _auth.value = AuthState.WaitingForEmailCode(
                emailPattern = state.codeInfo?.emailAddressPattern.orEmpty(),
                codeLength = state.codeInfo?.length?.takeIf { it > 0 } ?: 6
            )
            is TdApi.AuthorizationStateWaitRegistration -> _auth.value = AuthState.WaitingForRegistration(
                termsOfService = state.termsOfService?.text?.text?.takeIf { it.isNotBlank() },
                minUserAge = state.termsOfService?.minUserAge ?: 0
            )
            is TdApi.AuthorizationStateWaitPremiumPurchase -> _auth.value = AuthState.WaitingForPremiumPurchase(
                storeProductId = state.storeProductId.orEmpty(),
                supportEmail = state.supportEmailAddress.orEmpty()
            )
            is TdApi.AuthorizationStateReady -> loadMe()
            is TdApi.AuthorizationStateLoggingOut -> _auth.value = AuthState.LoggedOut
            is TdApi.AuthorizationStateClosed -> _auth.value = AuthState.LoggedOut
            else -> Unit
        }
    }

    private fun formatCodeDelivery(type: TdApi.AuthenticationCodeType?): String = when (type) {
        is TdApi.AuthenticationCodeTypeTelegramMessage -> "in your Telegram app"
        is TdApi.AuthenticationCodeTypeSms -> "by SMS"
        is TdApi.AuthenticationCodeTypeSmsWord -> "by SMS word"
        is TdApi.AuthenticationCodeTypeSmsPhrase -> "by SMS phrase"
        is TdApi.AuthenticationCodeTypeCall -> "via phone call"
        is TdApi.AuthenticationCodeTypeFlashCall -> "via flash call"
        is TdApi.AuthenticationCodeTypeMissedCall -> "via missed call"
        is TdApi.AuthenticationCodeTypeFragment -> "via Fragment"
        is TdApi.AuthenticationCodeTypeFirebaseAndroid,
        is TdApi.AuthenticationCodeTypeFirebaseIos -> "via Telegram app verification"
        else -> ""
    }

    private fun formatCodeTypeLabel(type: TdApi.AuthenticationCodeType?): String? = when (type) {
        is TdApi.AuthenticationCodeTypeTelegramMessage -> "Telegram message"
        is TdApi.AuthenticationCodeTypeSms,
        is TdApi.AuthenticationCodeTypeSmsWord,
        is TdApi.AuthenticationCodeTypeSmsPhrase -> "SMS"
        is TdApi.AuthenticationCodeTypeCall -> "phone call"
        is TdApi.AuthenticationCodeTypeFlashCall,
        is TdApi.AuthenticationCodeTypeMissedCall -> "call"
        is TdApi.AuthenticationCodeTypeFragment -> "Fragment"
        else -> null
    }

    private fun codeLengthFor(type: TdApi.AuthenticationCodeType?): Int = when (type) {
        is TdApi.AuthenticationCodeTypeTelegramMessage -> type.length
        is TdApi.AuthenticationCodeTypeSms -> type.length
        is TdApi.AuthenticationCodeTypeCall -> type.length
        is TdApi.AuthenticationCodeTypeMissedCall -> type.length
        is TdApi.AuthenticationCodeTypeFragment -> type.length
        is TdApi.AuthenticationCodeTypeFirebaseAndroid -> type.length
        is TdApi.AuthenticationCodeTypeFirebaseIos -> type.length
        else -> 5
    }

    private suspend fun loadMe() {
        val user = runCatching { call(TdApi.GetMe()) }.getOrNull()
        me = user
        _auth.value = if (user != null) {
            AuthState.Ready(
                userId = user.id,
                name = listOf(user.firstName, user.lastName).filter { it.isNotBlank() }.joinToString(" ")
                    .ifBlank { "Telegram user" },
                username = user.usernames?.activeUsernames?.firstOrNull(),
                phoneMasked = Format.phoneMasked(user.phoneNumber ?: "")
            )
        } else {
            AuthState.Ready(0L, "Telegram user", null, "")
        }
    }

    private suspend fun setTdlibParameters() {
        val id = resolveApiId()
        val hash = resolveApiHash()
        if (id <= 0 || hash.isBlank()) {
            _auth.value = AuthState.NeedsCredentials
            return
        }
        try {
            call(
                TdApi.SetTdlibParameters(
                    false,
                    databaseDir.absolutePath,
                    filesDir.absolutePath,
                    vaultKeys.databaseKey(),
                    true,
                    true,
                    true,
                    true,
                    id,
                    hash,
                    "en",
                    Build.MODEL ?: "Android",
                    "Android ${Build.VERSION.RELEASE}",
                    "MyCloud ${BuildConfig.TELEVAULT_VERSION}"
                ),
                120_000
            )
        } catch (e: TelegramException) {
            if ("API_ID" in e.message.orEmpty().uppercase() && BuildConfig.TELEGRAM_API_ID == 0) {
                settings.clearTelegramApiCredentials()
                _auth.value = AuthState.NeedsCredentials
            }
            throw e
        }
    }

    private fun resolveApiId(): Int = BuildConfig.TELEGRAM_API_ID

    private fun resolveApiHash(): String = BuildConfig.TELEGRAM_API_HASH.trim()

    suspend fun startAuthorization() {
        if (_auth.value is AuthState.NeedsCredentials) {
            setTdlibParameters()
        }
    }

    suspend fun configureApiCredentials(apiId: Int, apiHash: String) {
        val normalizedHash = apiHash.trim().lowercase()
        require(apiId > 0) { "Enter a valid numeric Telegram API ID." }
        require(normalizedHash.matches(Regex("[0-9a-f]{32}"))) {
            "API Hash must be a 32-character hexadecimal string."
        }
        settings.setTelegramApiCredentials(apiId, normalizedHash)
        setTdlibParameters()
    }

    suspend fun submitPhone(phoneE164: String) {
        var normalized = phoneE164.trim()
            .replace(" ", "")
            .replace("-", "")
            .replace("(", "")
            .replace(")", "")
        if (normalized.startsWith("00")) {
            normalized = "+" + normalized.drop(2)
        }
        require(normalized.matches(Regex("\\+[0-9]{7,15}"))) {
            "Use international format with country code, e.g. +8801XXXXXXXXX"
        }
        call(
            TdApi.SetAuthenticationPhoneNumber(
                normalized,
                TdApi.PhoneNumberAuthenticationSettings(false, false, false, false, false, null, null)
            )
        )
    }

    suspend fun resendCode() {
        call(TdApi.ResendAuthenticationCode(null))
    }

    suspend fun requestPasswordRecovery() {
        call(TdApi.RequestAuthenticationPasswordRecovery())
    }

    suspend fun submitCode(code: String) {
        call(TdApi.CheckAuthenticationCode(code.trim()))
    }

    suspend fun submitPassword(password: String) {
        call(TdApi.CheckAuthenticationPassword(password))
    }

    suspend fun submitEmail(email: String) {
        call(TdApi.SetAuthenticationEmailAddress(email.trim()))
    }

    suspend fun submitEmailCode(code: String) {
        call(TdApi.CheckAuthenticationEmailCode(TdApi.EmailAddressAuthenticationCode(code.trim())))
    }

    suspend fun register(firstName: String, lastName: String) {
        call(TdApi.RegisterUser(firstName.trim(), lastName.trim(), false))
    }

    suspend fun logout() {
        // LogOut leaves the TDLib client alive in WaitPhoneNumber so the user can
        // switch accounts without reusing a closed client or deleting other data.
        call(TdApi.LogOut(), 30_000)
        me = null
        _auth.value = AuthState.LoggedOut
    }

    suspend fun currentUser(): TdApi.User? = me ?: runCatching { call(TdApi.GetMe()) }.getOrNull()

    // ── CHANNEL OPERATIONS ───────────────────────────────────────────────────

    suspend fun getChat(chatId: Long): TdApi.Chat = call(TdApi.GetChat(chatId))

    suspend fun findExistingStorageChannel(chatId: Long): TdApi.Chat? {
        if (chatId == 0L) return null
        val chat = try {
            getChat(chatId)
        } catch (error: TelegramException) {
            val detail = error.message.orEmpty().uppercase()
            if (error.code == 404 || "CHAT_NOT_FOUND" in detail || "CHAT_ID_INVALID" in detail || "CHAT NOT FOUND" in detail) return null
            throw error
        }
        return chat.takeIf { it.type is TdApi.ChatTypeSupergroup }
    }

    /** Finds the account's channel by its pinned account-bound index, not title alone. */
    suspend fun findRegisteredStorageChannel(userId: Long): Pair<TdApi.Chat, Pair<Long, String>>? {
        val known = LinkedHashMap<Long, TdApi.Chat>()
        for (title in listOf("MyCloud Private Storage", "MyCloud Storage")) {
            runCatching { call(TdApi.SearchChats(title, null, 50)) }
                .getOrNull()?.chatIds?.forEach { id -> runCatching { getChat(id) }.getOrNull()?.let { known[id] = it } }
            runCatching { call(TdApi.SearchChatsOnServer(title, null, 50), 90_000) }
                .getOrNull()?.chatIds?.forEach { id -> runCatching { getChat(id) }.getOrNull()?.let { known[id] = it } }
        }

        for (chat in known.values) {
            if (chat.type !is TdApi.ChatTypeSupergroup) continue
            val pinned = getPinnedIndex(chat.id) ?: continue
            val index = com.itamadersomajinc.mycloud.core.data.vault.VaultJson.decodeIndex(pinned.second)
                ?: continue
            val accountMatches = index.ownerUserId == userId ||
                (index.ownerUserId == 0L && chat.title == "MyCloud Storage")
            if (accountMatches) return chat to pinned
        }
        return null
    }

    suspend fun verifyStorageChannel(chatId: Long, userId: Long) {
        val chat = getChat(chatId)
        val type = chat.type as? TdApi.ChatTypeSupergroup
            ?: error("The saved storage is not a channel")
        require(type.isChannel) { "The saved storage is not a channel" }
        val details = call(TdApi.GetSupergroup(type.supergroupId))
        require(details.usernames?.activeUsernames.orEmpty().isEmpty()) {
            "MyCloud storage must remain private"
        }
        val member = call(TdApi.GetChatMember(chatId, TdApi.MessageSenderUser(userId)))
        val canWrite = when (val status = member.status) {
            is TdApi.ChatMemberStatusCreator -> true
            is TdApi.ChatMemberStatusAdministrator -> status.rights?.canPostMessages == true
            else -> false
        }
        require(canWrite) { "MyCloud needs owner or posting permission in its private storage channel" }
    }

    suspend fun createStorageChannel(title: String, indexJson: String, userId: Long): StorageChannel {
        val chat = call(
            TdApi.CreateNewSupergroupChat(
                "MyCloud Private Storage",
                false,
                true,
                "Private storage used by MyCloud for this Telegram account's personal files.",
                null,
                0,
                false
            ),
            120_000
        )
        verifyStorageChannel(chat.id, userId)
        val message = sendText(chat.id, indexJson)
        runCatching {
            call(TdApi.PinChatMessage(chat.id, message.id, true, true))
        }.onFailure {
            TvLog.w(tag, "private storage index could not be pinned; using account-bound message recovery")
        }
        return StorageChannel(chat.id, chat.title, message.id)
    }

    suspend fun getPinnedIndex(chatId: Long): Pair<Long, String>? {
        val pinned = runCatching { call(TdApi.GetChatPinnedMessage(chatId)) }.getOrNull() ?: return null
        val text = (pinned.content as? TdApi.MessageText)?.text?.text ?: return null
        return pinned.id to text
    }

    suspend fun sendText(chatId: Long, text: String, replyToMessageId: Long = 0L): TdApi.Message {
        val content = TdApi.InputMessageText(TdApi.FormattedText(text, null), null, true)
        return call(
            TdApi.SendMessage(
                chatId,
                null,
                if (replyToMessageId > 0L)
                    TdApi.InputMessageReplyToMessage(replyToMessageId, null, 0, null) else null,
                sendOptions(),
                null,
                content
            ),
            120_000
        )
    }

    suspend fun editText(chatId: Long, messageId: Long, text: String): TdApi.Message = call(
        TdApi.EditMessageText(
            chatId,
            messageId,
            null,
            TdApi.InputMessageText(TdApi.FormattedText(text, null), null, true)
        ),
        120_000
    )

    suspend fun deleteMessages(chatId: Long, messageIds: List<Long>) {
        if (messageIds.isEmpty()) return
        call(TdApi.DeleteMessages(chatId, messageIds.toLongArray(), true), 120_000)
    }

    suspend fun chatHistory(chatId: Long, fromMessageId: Long = 0L, limit: Int = 100): List<TdApi.Message> {
        val page = call(TdApi.GetChatHistory(chatId, fromMessageId, 0, limit, false), 120_000)
        return page.messages?.toList().orEmpty()
    }

    /**
     * Uploads one encrypted chunk as a document replying to [replyToMessageId].
     * Progress is reported from TDLib `updateFile` events keyed by the unique
     * local chunk path, so parallel uploads cannot cross-report.
     */
    suspend fun uploadDocument(
        chatId: Long,
        path: String,
        replyToMessageId: Long = 0L,
        caption: String = "",
        onProgress: ((Long, Long) -> Unit)? = null
    ): UploadedDocument {
        val file = File(path)
        require(file.isFile) { "Chunk file missing: $path" }
        val key = file.name
        if (onProgress != null) uploadListeners[key] = onProgress
        try {
            val content = TdApi.InputMessageDocument(
                TdApi.InputDocument(TdApi.InputFileLocal(path), null, false),
                TdApi.FormattedText(caption, null)
            )
            val message = call(
                TdApi.SendMessage(
                    chatId,
                    null,
                    if (replyToMessageId > 0L)
                        TdApi.InputMessageReplyToMessage(replyToMessageId, null, 0, null) else null,
                    sendOptions(),
                    null,
                    content
                ),
                timeoutMs = 30 * 60_000
            )
            val doc = (message.content as? TdApi.MessageDocument)?.document
                ?: throw IllegalStateException("Telegram returned a message without a document")
            return UploadedDocument(
                messageId = message.id,
                fileId = doc.document?.id ?: 0,
                size = doc.document?.size ?: file.length()
            )
        } finally {
            uploadListeners.remove(key)
        }
    }

    data class UploadedDocument(val messageId: Long, val fileId: Int, val size: Long)

    /** Downloads a Telegram file and returns the local path TDLib used. */
    suspend fun downloadFile(
        fileId: Int,
        onProgress: ((Long, Long) -> Unit)? = null,
        timeoutMs: Long = 30 * 60_000
    ): String {
        if (onProgress != null) downloadListeners[fileId] = onProgress
        try {
            var file = call(TdApi.GetFile(fileId), 60_000)
            if (!file.local.isDownloadingCompleted) {
                runCatching { call(TdApi.DownloadFile(fileId, 32, 0, 0, false), 60_000) }
                val deadline = System.currentTimeMillis() + timeoutMs
                while (true) {
                    file = call(TdApi.GetFile(fileId), 60_000)
                    if (file.local.isDownloadingCompleted) break
                    if (file.local.path.isNullOrEmpty()) {
                        runCatching { call(TdApi.DownloadFile(fileId, 32, 0, 0, false), 60_000) }
                    }
                    if (System.currentTimeMillis() > deadline) {
                        throw IllegalStateException("Timed out downloading Telegram file $fileId")
                    }
                    kotlinx.coroutines.delay(250)
                }
            }
            return file.local.path ?: throw IllegalStateException("Telegram file has no local path")
        } finally {
            downloadListeners.remove(fileId)
        }
    }

    private fun handleFileProgress(file: TdApi.File) {
        val path = file.local?.path
        if (!path.isNullOrEmpty()) {
            val remote = file.remote
            val uploaded = remote?.uploadedSize ?: 0L
            if (uploaded > 0L) {
                uploadListeners[File(path).name]?.invoke(uploaded, file.size)
            }
        }
        downloadListeners[file.id]?.invoke(file.local?.downloadedSize ?: 0L, file.size)
    }

    private fun uploadDone(oldMessageId: Long) {
        TvLog.d(tag, "message $oldMessageId uploaded")
    }

    private fun sendOptions(): TdApi.MessageSendOptions = TdApi.MessageSendOptions(
        null,      // suggestedPostInfo
        true,      // disableNotification
        false,     // fromBackground
        false,     // protectContent
        false,     // allowPaidBroadcast
        0L,        // paidMessageStarCount
        false,     // updateOrderOfInstalledStickerSets
        null,      // schedulingState
        0L,        // effectId
        0,         // sendingId
        false      // onlyPreview
    )

    /** Waits until TDLib reports authorization state Ready (used by workers). */
    suspend fun awaitReady(timeoutMs: Long = 90_000) {
        withTimeout(timeoutMs) {
            auth.first { it is AuthState.Ready || it is AuthState.NeedsCredentials }
        }
    }

    fun close() {
        runCatching { client.send(TdApi.Close()) { } }
    }
}
