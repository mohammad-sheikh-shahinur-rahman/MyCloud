package com.itamadersomajinc.mycloud.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Button
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
fun StorageSetupScreen(
    status: String,
    onRetry: () -> Unit,
    onCreateReplacement: () -> Unit,
    onUseLocalMode: () -> Unit = {}
) {
    var confirmReplacement by remember { mutableStateOf(false) }
    val label = when (status) {
        "CHECKING" -> "Checking your cloud storage…"
        "CREATING" -> "Setting up your private storage…"
        "PREPARING" -> "Preparing your files…"
        "NEEDS_CONFIRMATION" -> "Your previous MyCloud storage can't be reached. Your cloud files haven't been deleted."
        "USER_RESTRICTED" -> "Telegram restricted this account from creating channels. Check Telegram's account restrictions or use MyCloud on this device instead."
        "ERROR" -> "We couldn't finish setting up your storage. Check your connection and try again."
        else -> "Connecting your Telegram account…"
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            BrandMark()
            Spacer(Modifier.height(24.dp))
            Text(if (status == "READY") "MyCloud is ready!" else "Setting up MyCloud", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            if (status != "ERROR" && status != "NEEDS_CONFIRMATION" && status != "USER_RESTRICTED") {
                Spacer(Modifier.height(24.dp))
                CircularProgressIndicator()
            } else {
                Spacer(Modifier.height(20.dp))
                if (status != "USER_RESTRICTED") Button(onClick = onRetry) { Text("Try again") }
                if (status == "NEEDS_CONFIRMATION") {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { confirmReplacement = true }) { Text("Create new private storage") }
                }
                if (status == "USER_RESTRICTED") {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = onUseLocalMode) { Text("Continue on this device") }
                }
            }
        }
    }

    if (confirmReplacement) {
        AlertDialog(
            onDismissRequest = { confirmReplacement = false },
            title = { Text("Create new storage?") },
            text = { Text("This creates a new private Telegram channel. It will not delete the previous channel or its files. Continue only if you understand that the old storage may remain inaccessible.") },
            confirmButton = {
                TextButton(onClick = { confirmReplacement = false; onCreateReplacement() }) { Text("Create new storage") }
            },
            dismissButton = { TextButton(onClick = { confirmReplacement = false }) { Text("Cancel") } }
        )
    }
}
