package com.itamadersomajinc.mycloud.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.itamadersomajinc.mycloud.BuildConfig
import com.itamadersomajinc.mycloud.core.AppContainer
import com.itamadersomajinc.mycloud.core.data.prefs.SettingsRepository
import com.itamadersomajinc.mycloud.core.native.NativeCore
import com.itamadersomajinc.mycloud.core.telegram.AuthState
import com.itamadersomajinc.mycloud.core.telegram.TdLibGateway
import com.itamadersomajinc.mycloud.core.util.TvLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Global app state: settings, real Telegram authorization, native diagnostics
 * and the biometric lock gate. Nothing here is a placeholder — every action
 * calls into TDLib or the native core.
 */
class AppViewModel(private val container: AppContainer) : ViewModel() {

    val settings: StateFlow<SettingsRepository.Settings> = container.settings.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, SettingsRepository.Settings())

    val localMode: StateFlow<Boolean> = settings
        .map { it.localMode }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /**
     * True only when developer-managed build configuration contains Telegram
     * API identifiers. Normal users never enter or store these values.
     */
    val telegramConfigured: StateFlow<Boolean> = settings
        .map {
            BuildConfig.TELEGRAM_API_ID > 0 && BuildConfig.TELEGRAM_API_HASH.isNotBlank()
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, BuildConfig.TELEGRAM_API_ID > 0)

    private val _auth = MutableStateFlow<AuthState>(AuthState.Initializing)
    val auth: StateFlow<AuthState> = _auth.asStateFlow()

    private var gatewayInstance: TdLibGateway? = null
    private var authForward: Job? = null

    /**
     * TDLib is created only for Telegram-backed flows. On-device mode must not
     * allocate a client or touch the network.
     */
    @Synchronized
    private fun gateway(): TdLibGateway {
        gatewayInstance?.let { return it }
        val created = container.telegram()
        authForward?.cancel()
        authForward = viewModelScope.launch {
            created.auth.collect { _auth.value = it }
        }
        gatewayInstance = created
        return created
    }

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _nativeInfo = MutableStateFlow<String?>(null)
    val nativeInfo: StateFlow<String?> = _nativeInfo.asStateFlow()

    private val _storageStatus = MutableStateFlow("IDLE")
    val storageStatus: StateFlow<String> = _storageStatus.asStateFlow()
    private var storageUserId: Long = 0L
    private var storageWorkingUserId: Long = 0L
    private var storageJob: Job? = null

    val nativeLoaded: Boolean get() = NativeCore.isLoaded

    init {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                NativeCore.requireLoaded()
                NativeCore.nativeInfo()
            }.onSuccess { _nativeInfo.value = it }
                .onFailure { TvLog.w("AppViewModel", "native info failed", it) }
        }
        // Start TDLib early so an existing session restores without a tap, but
        // never in on-device mode. An unconfigured build skips TDLib entirely so
        // the welcome screen opens immediately with the no-account option.
        viewModelScope.launch(Dispatchers.IO) {
            val prefs = container.settings.current()
            if (prefs.localMode) return@launch
            val configured =
                (BuildConfig.TELEGRAM_API_ID > 0 && BuildConfig.TELEGRAM_API_HASH.isNotBlank())
            if (!configured) {
                _error.value = null
                _auth.value = AuthState.NeedsCredentials
                return@launch
            }
            runCatching { gateway() }
                .onFailure { _error.value = "Telegram is temporarily unavailable. Please try again." }
        }
        viewModelScope.launch(Dispatchers.IO) {
            auth.collect { state ->
                if (state is AuthState.Ready && state.userId != 0L && storageUserId != state.userId) {
                    storageUserId = state.userId
                    initializeStorage(state.userId, allowReplacement = false)
                }
            }
        }
    }

    fun clearError() {
        _error.value = null
    }

    private val _loginStarted = MutableStateFlow(false)
    val loginStarted: StateFlow<Boolean> = _loginStarted.asStateFlow()

    fun startTelegramLogin() {
        _loginStarted.value = true
        viewModelScope.launch(Dispatchers.IO) {
            val configured =
                (BuildConfig.TELEGRAM_API_ID > 0 && BuildConfig.TELEGRAM_API_HASH.isNotBlank())
            if (!configured) {
                _loginStarted.value = false
                _error.value = null
                _auth.value = AuthState.NeedsCredentials
                return@launch
            }
            action { gateway().startAuthorization() }
        }
    }

    fun submitPhone(phone: String) = action {
        gateway().submitPhone(phone)
    }

    fun submitCode(code: String) = action {
        gateway().submitCode(code)
    }

    fun resendCode() = action {
        gateway().resendCode()
    }

    fun submitPassword(password: String) = action {
        gateway().submitPassword(password)
    }

    fun requestPasswordRecovery() = action {
        gateway().requestPasswordRecovery()
    }

    fun submitEmail(email: String) = action {
        gateway().submitEmail(email)
    }

    fun submitEmailCode(code: String) = action {
        gateway().submitEmailCode(code)
    }

    fun register(first: String, last: String) = action {
        gateway().register(first, last)
    }

    fun logout() = action {
        gateway().logout()
        container.settings.clearStorageChannel()
        _loginStarted.value = false
        storageJob?.cancel()
        storageJob = null
        storageWorkingUserId = 0L
        _storageStatus.value = "IDLE"
        storageUserId = 0L
    }

    /** Opens the vault without a Telegram account; everything stays on this device. */
    fun useLocalMode() {
        viewModelScope.launch(Dispatchers.IO) {
            _error.value = null
            _loginStarted.value = false
            storageJob?.cancel()
            storageJob = null
            storageWorkingUserId = 0L
            _storageStatus.value = "IDLE"
            storageUserId = 0L
            container.settings.setLocalMode(true)
        }
    }

    /** Leaves on-device mode and starts the real Telegram sign-in flow. */
    fun connectTelegram() {
        viewModelScope.launch(Dispatchers.IO) {
            container.settings.setLocalMode(false)
            startTelegramLogin()
        }
    }

    fun retryStorageSetup() {
        val userId = (auth.value as? AuthState.Ready)?.userId ?: return
        initializeStorage(userId, allowReplacement = false)
    }

    fun confirmReplacementStorage() {
        val userId = (auth.value as? AuthState.Ready)?.userId ?: return
        initializeStorage(userId, allowReplacement = true)
    }

    private fun initializeStorage(userId: Long, allowReplacement: Boolean) {
        if (storageWorkingUserId == userId && storageJob?.isActive == true) return
        storageJob?.cancel()
        storageWorkingUserId = userId
        storageJob = viewModelScope.launch(Dispatchers.IO) {
            _storageStatus.value = "CHECKING"
            try {
                container.vault.ensureChannel(allowReplacement = allowReplacement) { stage -> _storageStatus.value = stage }
                _storageStatus.value = "PREPARING"
                container.vault.recoverFromTelegram()
                _storageStatus.value = "READY"
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                _storageStatus.value = if (t is com.itamadersomajinc.mycloud.core.data.vault.VaultRepository.StorageChannelUnavailableException) {
                    "NEEDS_CONFIRMATION"
                } else if ((t as? TdLibGateway.TelegramException)?.code == 403 &&
                    t.message.orEmpty().uppercase().contains("USER_RESTRICTED")) {
                    "USER_RESTRICTED"
                } else "ERROR"
                val detail = (t as? TdLibGateway.TelegramException)?.let { " code=${it.code} message=${it.message}" }.orEmpty()
                TvLog.w("AppViewModel", "private storage initialization failed (${t.javaClass.simpleName})$detail", t)
            } finally {
                if (storageWorkingUserId == userId) storageWorkingUserId = 0L
            }
        }
    }

    fun selfTest() = action {
        val result = NativeCore.nativeSelfTest()
        TvLog.i("AppViewModel", "self-test: $result")
        _nativeInfo.value = result
    }

    private fun action(block: suspend () -> Unit) {
        if (_busy.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _busy.value = true
            runCatching { block() }
                .onFailure { t ->
                    val raw = (t as? TdLibGateway.TelegramException)?.message.orEmpty().uppercase()
                    _error.value = when {
                        "PHONE_NUMBER_INVALID" in raw -> "That phone number doesn't look right. Check it and try again."
                        "PHONE_CODE_INVALID" in raw || "PHONE_CODE_EXPIRED" in raw -> "That verification code is incorrect or expired. Request a new code and try again."
                        "PASSWORD_HASH_INVALID" in raw -> "That two-step verification password is incorrect. Try again."
                        "FLOOD_WAIT" in raw || "TOO_MANY" in raw -> "Telegram needs you to wait before trying again. Please try later."
                        "NETWORK" in raw || "CONNECTION" in raw -> "Check your internet connection and try again."
                        t is IllegalStateException && t.message?.contains("unavailable in this app build") == true -> t.message
                        else -> "Telegram couldn't complete this step. Check your connection and try again."
                    }
                    // Error messages can contain submitted values; log only the exception type.
                    TvLog.w("AppViewModel", "authentication/action failed (${t.javaClass.simpleName})")
                }
            _busy.value = false
        }
    }
}
