package com.itamadersomajinc.mycloud.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.itamadersomajinc.mycloud.BuildConfig
import com.itamadersomajinc.mycloud.core.util.Format
import com.itamadersomajinc.mycloud.ui.SettingsViewModel
import com.itamadersomajinc.mycloud.ui.VaultViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: SettingsViewModel,
    vault: VaultViewModel,
    userName: String,
    userPhone: String,
    localMode: Boolean = false,
    onLogout: () -> Unit,
    onConnectTelegram: () -> Unit = onLogout
) {
    val context = LocalContext.current
    val prefs by settings.settings.collectAsStateWithLifecycle()
    val message by settings.message.collectAsStateWithLifecycle()
    val native by settings.nativeInfo.collectAsStateWithLifecycle()
    val selfTest by settings.selfTest.collectAsStateWithLifecycle()
    val history by settings.backupHistory.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }


    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            settings.clearMessage()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("Settings", fontWeight = FontWeight.SemiBold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { insets ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(insets),
            contentPadding = PaddingValues(bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            item {
                SettingsSection("Account", Icons.Outlined.Security) {
                    SettingRow("Signed in as", userName)
                    SettingRow("Phone", userPhone)
                    if (localMode) {
                        Text(
                            "On-device mode needs no Telegram account. Connect one whenever you " +
                                "want an encrypted cloud backup as well.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = if (localMode) onConnectTelegram else onLogout) {
                        Text(if (localMode) "Connect Telegram" else "Switch Telegram account")
                    }
                }
            }

            item {
                SettingsSection("Private cloud storage", Icons.Outlined.Storage) {
                    SettingRow(
                        "Storage",
                        when {
                            localMode -> "On this device (Telegram not connected)"
                            prefs.storageChatId != 0L -> "Connected to your private Telegram channel"
                            else -> "Initializing"
                        }
                    )
                    Text(
                        if (localMode) {
                            "Files are encrypted in MyCloud's private app storage on this device. " +
                                "Connect Telegram to add a private cloud copy."
                        } else {
                            "MyCloud stores your files in a private channel in your Telegram account. " +
                                "The channel stays private and is used only by this account."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!localMode) {
                        Spacer(Modifier.height(8.dp))
                        FilledTonalButton(onClick = { settings.recoverFromTelegram() }) {
                            Icon(Icons.Outlined.Restore, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Check for cloud files")
                        }
                    }
                }
            }

            item {
                SettingsSection("Encryption", Icons.Outlined.Lock) {
                    ToggleRow(
                        "Client-side encryption",
                        "AES-256-GCM with a Keystore-held key; " +
                            if (localMode) "files stay encrypted on this device."
                            else "Telegram only ever stores ciphertext.",
                        prefs.clientSideEncryption
                    ) { settings.setClientSideEncryption(it) }
                    ToggleRow(
                        "Compress before encrypting",
                        "Zstandard level 3 for compressible files (media is usually stored as-is).",
                        prefs.compressUploads
                    ) { settings.setCompressUploads(it) }
                    Text(
                        "Chunk size: ${prefs.chunkSizeMb} MB",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                    Slider(
                        value = prefs.chunkSizeMb.toFloat(),
                        onValueChange = { settings.setChunkSizeMb(it.toInt()) },
                        valueRange = 5f..50f,
                        steps = 8
                    )
                }
            }

            item {
                SettingsSection("Backup", Icons.Outlined.Backup) {
                    ToggleRow(
                        "Automatic backup",
                        "Periodic WorkManager job every 6 hours, respecting the constraints below.",
                        prefs.autoBackupEnabled
                    ) { settings.setAutoBackup(it, context) }
                    ToggleRow("Wi-Fi only", "Uploads wait for an unmetered network.", prefs.wifiOnlyBackup) {
                        settings.setWifiOnly(it)
                    }
                    ToggleRow("Charging only", "Run backups only while charging.", prefs.chargeOnlyBackup) {
                        settings.setChargeOnly(it)
                    }
                    ToggleRow("Include videos", "Videos are chunked and encrypted like photos.", prefs.backupVideos) {
                        settings.setBackupVideos(it)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { settings.runBackupNow(context) }) { Text("Back up now") }
                        if (!localMode) {
                            FilledTonalButton(onClick = { vault.recover() }) { Text("Restore vault") }
                        }
                    }
                    SettingRow("Last backup", Format.dateTime(prefs.lastBackupAt))
                }
            }

            if (history.isNotEmpty()) {
                item {
                    SettingsSection("Backup history", Icons.Outlined.Sync) {
                        history.take(6).forEach { run ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "${run.source.lowercase().replaceFirstChar { it.uppercase() }} · " +
                                            Format.dateTime(run.finishedAt),
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    Text(
                                        "${run.uploaded} uploaded · ${run.failed} failed · ${Format.bytes(run.bytes)}" +
                                            (run.message?.let { " · $it" } ?: ""),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    if (run.success) "OK" else "Failed",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (run.success) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }

            item {
                SettingsSection("On-device AI", Icons.Outlined.Memory) {
                    ToggleRow("Media indexing", "Build text, label, hash and face index locally.", prefs.aiIndexing) {
                        settings.setAiIndexing(it)
                    }
                    ToggleRow("OCR", "Extract text from photos (ML Kit).", prefs.ocrEnabled) { settings.setOcr(it) }
                    ToggleRow("Bangla OCR", "Use bundled Tesseract Bengali model.", prefs.banglaOcrEnabled) {
                        settings.setBanglaOcr(it)
                    }
                    ToggleRow("Scene labels", "Group photos as food, document, nature…", prefs.labelCategories) {
                        settings.setLabels(it)
                    }
                    ToggleRow("Duplicate detection", "Perceptual hash comparison.", prefs.duplicateDetection) {
                        settings.setDuplicates(it)
                    }
                    ToggleRow("Face grouping", "Cluster faces into people albums locally.", prefs.faceClustering) {
                        settings.setFaces(it)
                    }
                }
            }

            item {
                SettingsSection("Offline storage", Icons.Outlined.Storage) {
                    Text(
                        "Offline cache limit: ${prefs.offlineCacheLimitGb} GB",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Slider(
                        value = prefs.offlineCacheLimitGb.toFloat(),
                        onValueChange = { settings.setOfflineCacheLimitGb(it.toInt()) },
                        valueRange = 1f..100f,
                        steps = 98
                    )
                    Text(
                        "Least-recently played copies are removed first when space is needed. Cloud files are never deleted.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item {
                SettingsSection("Privacy & security", Icons.Outlined.Lock) {
                    ToggleRow(
                        "Biometric app lock",
                        "Require fingerprint, face or device credential to open MyCloud.",
                        prefs.biometricLock
                    ) { settings.setBiometricLock(it) }
                    Text(
                        "Auto-lock after ${prefs.autoLockMinutes} min in background",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                    Slider(
                        value = prefs.autoLockMinutes.toFloat(),
                        onValueChange = { settings.setAutoLockMinutes(it.toInt()) },
                        valueRange = 0f..30f,
                        steps = 5
                    )
                    Text(
                        "MyCloud never logs phone numbers, codes, passwords or keys. " +
                            "There is no analytics and no custom backend. Secret Chats use Telegram's own " +
                            "end-to-end encryption and are separate from encrypted vault chunks.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item {
                SettingsSection("Diagnostics", Icons.Outlined.Memory) {
                    SettingRow("Native core", if (native != null) "loaded" else "unavailable")
                    native?.let { info ->
                        Text(
                            info.toString(2),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { settings.runSelfTest() }) { Text("Run self-test") }
                        FilledTonalButton(onClick = { settings.clearCaches() }) {
                            Icon(Icons.Outlined.DeleteSweep, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Clear temp")
                        }
                    }
                    selfTest?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            item {
                SettingsSection("About", Icons.Outlined.Security) {
                    SettingRow("App", "MyCloud ${BuildConfig.TELEVAULT_VERSION}")
                    SettingRow("Publisher", "IT Amadersomaj Inc.")
                    SettingRow("Package", BuildConfig.APPLICATION_ID)
                    SettingRow("License", "MIT (original TeleVault)")
                    Text(
                        "Built on the original TeleVault C++ core (crypto, chunking, compression) " +
                            "through JNI, with Telegram transport by TDLib.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSection(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun SettingRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
