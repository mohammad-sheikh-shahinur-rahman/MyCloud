package com.itamadersomajinc.mycloud.ui

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.itamadersomajinc.mycloud.core.AppContainer
import com.itamadersomajinc.mycloud.core.telegram.AuthState
import com.itamadersomajinc.mycloud.ui.auth.AuthFailureScreen
import com.itamadersomajinc.mycloud.ui.auth.AuthScreen
import com.itamadersomajinc.mycloud.ui.auth.WelcomeScreen
import com.itamadersomajinc.mycloud.ui.auth.StorageSetupScreen
import com.itamadersomajinc.mycloud.ui.lock.LockScreen
import com.itamadersomajinc.mycloud.ui.navigation.MainScaffold
import com.itamadersomajinc.mycloud.ui.splash.SplashScreen

class ContainerViewModelFactory(private val container: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = when {
        modelClass.isAssignableFrom(LibraryViewModel::class.java) -> LibraryViewModel(container) as T
        modelClass.isAssignableFrom(VaultViewModel::class.java) -> VaultViewModel(container) as T
        modelClass.isAssignableFrom(SettingsViewModel::class.java) -> SettingsViewModel(container) as T
        modelClass.isAssignableFrom(FolderSyncViewModel::class.java) -> FolderSyncViewModel(container) as T
        else -> error("Unknown ViewModel ${modelClass.name}")
    }
}

@Composable
fun AppRoot(
    appViewModel: AppViewModel,
    container: AppContainer,
    requestPermissions: () -> Unit
) {
    val auth by appViewModel.auth.collectAsStateWithLifecycle()
    val settings by appViewModel.settings.collectAsStateWithLifecycle()
    val busy by appViewModel.busy.collectAsStateWithLifecycle()
    val error by appViewModel.error.collectAsStateWithLifecycle()
    val loginStarted by appViewModel.loginStarted.collectAsStateWithLifecycle()
    val storageStatus by appViewModel.storageStatus.collectAsStateWithLifecycle()
    val localMode by appViewModel.localMode.collectAsStateWithLifecycle()
    val telegramConfigured by appViewModel.telegramConfigured.collectAsStateWithLifecycle()

    var unlocked by rememberSaveable { mutableStateOf(false) }
    var permissionsRequested by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(settings.biometricLock) {
        if (!settings.biometricLock) unlocked = true
    }

    LaunchedEffect(auth, localMode) {
        val readyToUse = localMode || auth is AuthState.Ready
        if (readyToUse && !permissionsRequested) {
            permissionsRequested = true
            requestPermissions()
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        if (localMode) {
            when {
                settings.biometricLock && !unlocked -> LockScreen(
                    userName = "On this device",
                    onUnlocked = { unlocked = true }
                )
                else -> MainScaffold(
                    container = container,
                    userName = "On this device",
                    userPhone = "On-device mode",
                    onLogout = appViewModel::connectTelegram,
                    localMode = true,
                    onConnectTelegram = appViewModel::connectTelegram
                )
            }
        } else Crossfade(targetState = auth, label = "root") { state ->
            when (state) {
                is AuthState.Initializing -> SplashScreen("Connecting to Telegram…")

                is AuthState.WaitingForNetwork -> SplashScreen("Waiting for network…")

                is AuthState.NeedsCredentials -> WelcomeScreen(
                    busy = busy,
                    error = error,
                    telegramConfigured = telegramConfigured,
                    onContinue = appViewModel::startTelegramLogin,
                    onUseLocalMode = appViewModel::useLocalMode,
                    onClearError = appViewModel::clearError
                )

                is AuthState.WaitingForPhone,
                is AuthState.LoggedOut -> if (!loginStarted) {
                    WelcomeScreen(
                        busy = busy,
                        error = error,
                        telegramConfigured = telegramConfigured,
                        onContinue = appViewModel::startTelegramLogin,
                        onUseLocalMode = appViewModel::useLocalMode,
                        onClearError = appViewModel::clearError
                    )
                } else AuthScreen(
                    state = state,
                    busy = busy,
                    error = error,
                    onPhone = appViewModel::submitPhone,
                    onCode = appViewModel::submitCode,
                    onPassword = appViewModel::submitPassword,
                    onEmail = appViewModel::submitEmail,
                    onEmailCode = appViewModel::submitEmailCode,
                    onRegister = appViewModel::register,
                    onResendCode = appViewModel::resendCode,
                    onClearError = appViewModel::clearError
                )

                is AuthState.WaitingForCode,
                is AuthState.WaitingForPassword,
                is AuthState.WaitingForEmail,
                is AuthState.WaitingForEmailCode,
                is AuthState.WaitingForRegistration -> AuthScreen(
                    state = state,
                    busy = busy,
                    error = error,
                    onPhone = appViewModel::submitPhone,
                    onCode = appViewModel::submitCode,
                    onPassword = appViewModel::submitPassword,
                    onEmail = appViewModel::submitEmail,
                    onEmailCode = appViewModel::submitEmailCode,
                    onRegister = appViewModel::register,
                    onResendCode = appViewModel::resendCode,
                    onClearError = appViewModel::clearError
                )

                is AuthState.WaitingForPremiumPurchase -> AuthFailureScreen(
                    message = "Telegram requires a Premium purchase before this number can sign in. " +
                        "You can still use MyCloud on this device.",
                    onRetry = appViewModel::startTelegramLogin,
                    onUseLocalMode = appViewModel::useLocalMode
                )

                is AuthState.Failed -> AuthFailureScreen(
                    message = friendlyAuthError(state.message),
                    onRetry = appViewModel::startTelegramLogin,
                    onUseLocalMode = appViewModel::useLocalMode
                )

                is AuthState.Ready -> {
                    when {
                        storageStatus != "READY" -> StorageSetupScreen(
                            status = storageStatus,
                            onRetry = appViewModel::retryStorageSetup,
                            onCreateReplacement = appViewModel::confirmReplacementStorage,
                            onUseLocalMode = appViewModel::useLocalMode
                        )
                        settings.biometricLock && !unlocked -> LockScreen(
                            userName = state.name,
                            onUnlocked = { unlocked = true }
                        )
                        else -> Box(Modifier.fillMaxSize()) {
                            MainScaffold(
                                container = container,
                                userName = state.name,
                                userPhone = state.phoneMasked,
                                onLogout = appViewModel::logout
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun friendlyAuthError(message: String): String {
    val error = message.uppercase()
    return when {
        "PHONE_NUMBER_INVALID" in error -> "That phone number doesn't look right. Check it and try again."
        "PHONE_CODE_INVALID" in error || "PHONE_CODE_EXPIRED" in error -> "That verification code is incorrect or expired. Request a new code and try again."
        "PASSWORD_HASH_INVALID" in error -> "That two-step verification password is incorrect. Try again."
        "FLOOD_WAIT" in error || "TOO_MANY" in error -> "Telegram needs you to wait before trying again. Please try later."
        "NETWORK" in error || "CONNECTION" in error -> "Check your internet connection and try again."
        else -> "Telegram couldn't complete sign-in. Please check your connection and try again."
    }
}
