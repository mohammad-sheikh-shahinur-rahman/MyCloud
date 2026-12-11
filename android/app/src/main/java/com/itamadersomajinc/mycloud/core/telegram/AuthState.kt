package com.itamadersomajinc.mycloud.core.telegram

/** Observable Telegram authorization state (real TDLib states only). */
sealed interface AuthState {
    data object Initializing : AuthState
    data object NeedsCredentials : AuthState
    data object WaitingForPhone : AuthState
    data object WaitingForNetwork : AuthState
    data class WaitingForCode(
        val phoneMasked: String,
        val deliveryMethod: String,
        val codeLength: Int,
        val nextType: String?,
        val timeoutSeconds: Int
    ) : AuthState

    data class WaitingForPassword(val hint: String?, val hasRecoveryEmail: Boolean) : AuthState
    data object WaitingForEmail : AuthState
    data class WaitingForEmailCode(val emailPattern: String = "", val codeLength: Int = 6) : AuthState
    data class WaitingForRegistration(
        val termsOfService: String? = null,
        val minUserAge: Int = 0
    ) : AuthState

    data class WaitingForPremiumPurchase(
        val storeProductId: String = "",
        val supportEmail: String = ""
    ) : AuthState

    data class Ready(val userId: Long, val name: String, val username: String?, val phoneMasked: String) : AuthState
    data object LoggedOut : AuthState
    data class Failed(val code: Int, val message: String) : AuthState
}
