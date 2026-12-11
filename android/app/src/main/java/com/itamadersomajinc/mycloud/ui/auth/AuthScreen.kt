package com.itamadersomajinc.mycloud.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.itamadersomajinc.mycloud.core.telegram.AuthState
import com.itamadersomajinc.mycloud.core.util.Format

/**
 * Real Telegram authorization UI. Each state below maps to an actual TDLib
 * authorization state; the app never shows a "logged in" screen unless TDLib
 * reported `authorizationStateReady`.
 */
@Composable
fun AuthScreen(
    state: AuthState,
    busy: Boolean,
    error: String?,
    onPhone: (String) -> Unit,
    onCode: (String) -> Unit,
    onPassword: (String) -> Unit,
    onEmail: (String) -> Unit,
    onEmailCode: (String) -> Unit,
    onRegister: (String, String) -> Unit,
    onResendCode: () -> Unit,
    onClearError: () -> Unit
) {
    var phone by remember { mutableStateOf("+880") }
    var code by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var emailCode by remember { mutableStateOf("") }
    var firstName by remember { mutableStateOf("") }
    var lastName by remember { mutableStateOf("") }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState()),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            BrandMark()
            Spacer(Modifier.height(24.dp))

            val isCode = state is AuthState.WaitingForCode
            val isPassword = state is AuthState.WaitingForPassword

            Text(
                text = when (state) {
                    is AuthState.WaitingForCode -> "Enter the code"
                    is AuthState.WaitingForPassword -> "Two-step verification"
                    is AuthState.WaitingForEmail -> "Confirm your e-mail"
                    is AuthState.WaitingForEmailCode -> "E-mail code"
                    is AuthState.WaitingForRegistration -> "Create your account"
                    is AuthState.LoggedOut -> "Sign in to Telegram"
                    else -> "Sign in to Telegram"
                },
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = when (state) {
                    is AuthState.WaitingForCode ->
                        "We sent a ${state.codeLength}-digit code to ${state.phoneMasked}" +
                            if (state.deliveryMethod.isNotBlank()) " ${state.deliveryMethod}" else ""
                    is AuthState.WaitingForPassword ->
                        state.hint?.let { "Your password hint: $it" } ?: "Your account is protected by a password."
                    else -> "MyCloud stores your encrypted files in your own Telegram account. " +
                        "No MyCloud server ever sees your data."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(28.dp))

            if (state is AuthState.WaitingForRegistration) {
                OutlinedTextField(
                    value = firstName,
                    onValueChange = { firstName = it },
                    label = { Text("First name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = lastName,
                    onValueChange = { lastName = it },
                    label = { Text("Last name (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(20.dp))
                PrimaryButton(
                    text = "Create account",
                    busy = busy,
                    enabled = firstName.isNotBlank()
                ) { onRegister(firstName, lastName) }
            }

            if (state is AuthState.WaitingForEmail) {
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("E-mail address") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(20.dp))
                PrimaryButton("Continue", busy, email.contains("@")) { onEmail(email) }
            }

            if (state is AuthState.WaitingForEmailCode) {
                OutlinedTextField(
                    value = emailCode,
                    onValueChange = { emailCode = it.filter(Char::isLetterOrDigit) },
                    label = { Text("Code from e-mail") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(20.dp))
                PrimaryButton("Confirm", busy, emailCode.isNotBlank()) { onEmailCode(emailCode) }
            }

            if (state is AuthState.WaitingForPassword) {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(20.dp))
                PrimaryButton("Unlock", busy, password.isNotBlank()) { onPassword(password) }
            }

            if (state is AuthState.WaitingForCode) {
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.filter(Char::isDigit) },
                    label = { Text("Login code") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(20.dp))
                PrimaryButton("Continue", busy, code.isNotBlank()) { onCode(code) }
            }

            if (state is AuthState.WaitingForPhone || state is AuthState.LoggedOut) {
                OutlinedTextField(
                    value = phone,
                    onValueChange = { input ->
                        phone = if (input.isEmpty() || input.startsWith("+")) input
                        else "+" + input.filter(Char::isDigit)
                    },
                    label = { Text("Phone number") },
                    placeholder = { Text("+8801XXXXXXXXX") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(20.dp))
                PrimaryButton("Send code", busy, phone.length >= 8) { onPhone(phone) }
            }

            if (error != null) {
                Spacer(Modifier.height(16.dp))
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onClearError) { Text("Dismiss") }
                    }
                }
            }

            Spacer(Modifier.height(28.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Outlined.Shield,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.size(6.dp))
                Text(
                    "Login by SMS, in-app code and 2FA password — nothing is simulated.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (state is AuthState.WaitingForCode) {
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = onResendCode, enabled = !busy) {
                    Text("Resend code")
                }
                Text(
                    "Telegram controls when another code can be sent.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
fun PrimaryButton(
    text: String,
    busy: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        enabled = enabled && !busy,
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp),
        shape = RoundedCornerShape(14.dp)
    ) {
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary
            )
        } else {
            Text(text, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun BrandMark() {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.size(88.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                Icons.Outlined.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(40.dp)
            )
        }
    }
}

@Composable
fun WelcomeScreen(
    busy: Boolean,
    error: String?,
    telegramConfigured: Boolean = true,
    onContinue: () -> Unit,
    onUseLocalMode: () -> Unit = {},
    onClearError: () -> Unit
) {
    Box(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(horizontal = 28.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            BrandMark()
            Spacer(Modifier.height(28.dp))
            Text("Welcome to MyCloud", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            Text(
                "Connect your personal Telegram account to access your private cloud storage.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(28.dp))
            if (telegramConfigured) {
                PrimaryButton("Continue with Telegram", busy, true, onContinue)
                Spacer(Modifier.height(14.dp))
                Text(
                    "Connect your Telegram account to securely access your personal cloud storage.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(18.dp))
                TextButton(onClick = onUseLocalMode, enabled = !busy) {
                    Text("Use MyCloud without Telegram")
                }
                Text(
                    "No account needed. Files are stored in this app's private storage on this device only.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            } else {
                PrimaryButton("Open MyCloud without Telegram", busy, true, onUseLocalMode)
                Spacer(Modifier.height(12.dp))
                Text(
                    "No account needed. Files are encrypted and stored on this device only.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

            }
            if (error != null) {
                Spacer(Modifier.height(20.dp))
                Text(error, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                TextButton(onClick = onClearError) { Text("Dismiss") }
            }
        }
    }
}

@Composable
fun AuthFailureScreen(
    message: String,
    onRetry: () -> Unit,
    onUseLocalMode: (() -> Unit)? = null
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            BrandMark()
            Spacer(Modifier.height(24.dp))
            Text("We couldn't connect", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(8.dp))
            Text(message, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(20.dp))
            PrimaryButton("Try again", false, true, onRetry)
            if (onUseLocalMode != null) {
                Spacer(Modifier.height(10.dp))
                TextButton(onClick = onUseLocalMode) { Text("Use MyCloud without Telegram") }
            }
        }
    }
}
