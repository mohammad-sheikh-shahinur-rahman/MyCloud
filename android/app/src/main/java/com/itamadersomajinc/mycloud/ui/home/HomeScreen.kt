package com.itamadersomajinc.mycloud.ui.home

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.itamadersomajinc.mycloud.core.util.Format
import com.itamadersomajinc.mycloud.ui.LibraryViewModel
import com.itamadersomajinc.mycloud.ui.SettingsViewModel
import com.itamadersomajinc.mycloud.ui.VaultViewModel
import com.itamadersomajinc.mycloud.ui.components.EmptyState
import com.itamadersomajinc.mycloud.ui.components.ProgressBlock
import com.itamadersomajinc.mycloud.ui.components.SectionHeader
import com.itamadersomajinc.mycloud.ui.components.StatTile

@Composable
fun HomeScreen(
    library: LibraryViewModel,
    vault: VaultViewModel,
    settings: SettingsViewModel,
    userName: String,
    userPhone: String,
    localMode: Boolean = false,
    onOpenPhotos: () -> Unit,
    onOpenFiles: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSearch: () -> Unit
) {
    val context = LocalContext.current
    val stats by vault.stats.collectAsStateWithLifecycle()
    val files by vault.files.collectAsStateWithLifecycle()
    val uploads by vault.uploads.collectAsStateWithLifecycle()
    val download by vault.download.collectAsStateWithLifecycle()
    val media by library.media.collectAsStateWithLifecycle()
    val albums by library.albums.collectAsStateWithLifecycle()
    val indexed by library.indexedCount.collectAsStateWithLifecycle()
    val ocrCount by library.ocrCount.collectAsStateWithLifecycle()
    val faces by library.faceCount.collectAsStateWithLifecycle()
    val prefs by settings.settings.collectAsStateWithLifecycle()

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            vault.upload(context, uri, null)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.18f),
                        MaterialTheme.colorScheme.background
                    )
                )
            ),
        contentAlignment = Alignment.TopCenter
    ) {
    LazyColumn(
        modifier = Modifier.widthIn(max = 840.dp).fillMaxSize(),
        contentPadding = PaddingValues(bottom = 40.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "MyCloud",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        if (localMode) "On-device vault · no account needed"
                        else "Encrypted backup in your own Telegram",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .size(48.dp)
                        .border(1.dp, Color.White.copy(alpha = 0.78f), CircleShape)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            userName.take(1).uppercase().ifBlank { "M" },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
        }

        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                shape = RoundedCornerShape(28.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                ),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    Color.White.copy(alpha = 0.72f)
                )
            ) {
                Column(Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Outlined.CloudDone,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (localMode) "Local mode" else "Connected as $userName",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Text(
                        if (localMode) "Files stay encrypted on this device" else userPhone,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        Metric("Vault size", Format.bytes(stats.bytes))
                        Metric("Files", stats.files.toString())
                        Metric("Chunks", stats.chunks.toString())
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (localMode) {
                            "On-device storage · AES-256-GCM " +
                                if (prefs.clientSideEncryption) "on" else "off"
                        } else {
                            "Channel ${if (prefs.storageChatId != 0L) "ready" else "not created yet"} · " +
                                "AES-256-GCM " + if (prefs.clientSideEncryption) "on" else "off"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = { picker.launch(arrayOf("*/*")) },
                    modifier = Modifier.weight(1f).height(54.dp),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Icon(Icons.Outlined.CloudUpload, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (localMode) "Import" else "Upload")
                }
                FilledTonalButton(
                    onClick = { settings.runBackupNow(context) },
                    modifier = Modifier.weight(1f).height(54.dp),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Icon(Icons.Outlined.PhotoLibrary, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Back up")
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatTile("On device", media.size.toString(), Icons.Outlined.PhotoLibrary, Modifier.weight(1f))
                StatTile("Albums", albums.size.toString(), Icons.Outlined.Folder, Modifier.weight(1f))
                StatTile("Indexed", indexed.toString(), Icons.Outlined.AutoAwesome, Modifier.weight(1f))
            }
        }

        if (uploads.isNotEmpty() || download != null) {
            item { SectionHeader("Transfers") }
            items(uploads) { progress ->
                ProgressBlock(
                    title = progress.fileName,
                    fraction = progress.fraction,
                    detail = "${progress.phase.name.lowercase().replaceFirstChar { it.uppercase() }} · " +
                        "${Format.bytes(progress.bytesDone)} / ${Format.bytes(progress.bytesTotal)}" +
                        if (progress.chunkCount > 0) " · chunk ${progress.chunkIndex + 1}/${progress.chunkCount}" else ""
                )
            }
            download?.let { d ->
                item {
                    ProgressBlock(
                        title = d.fileName,
                        fraction = d.fraction,
                        detail = "Downloading · ${Format.bytes(d.bytesDone)} / ${Format.bytes(d.bytesTotal)}"
                    )
                }
            }
        }

        item {
            SectionHeader(if (localMode) "Recent files" else "Recent uploads") {
                TextButton(onClick = onOpenFiles) { Text("See all") }
            }
        }

        if (files.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Outlined.Storage,
                    title = "Your vault is empty",
                    message = if (localMode) {
                        "Import a file or back up your camera roll. Files are encrypted on this device and never leave it."
                    } else {
                        "Upload a file or run a camera-roll backup — every chunk is encrypted on this device before it is sent to Telegram."
                    },
                    action = {
                        FilledTonalButton(onClick = { picker.launch(arrayOf("*/*")) }) {
                            Text(if (localMode) "Import a file" else "Upload a file")
                        }
                    }
                )
            }
        } else {
            items(files.take(4)) { file ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                if (file.kind.name == "PHOTO" || file.kind.name == "VIDEO")
                                    Icons.Outlined.PhotoLibrary else Icons.Outlined.Folder,
                                contentDescription = null
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(file.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                        Text(
                            "${Format.bytes(file.size)} · ${file.chunks.size} chunk(s) · " +
                                Format.relative(file.createdAt),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item {
            SectionHeader("On-device AI") {
                TextButton(onClick = { library.indexLibrary() }) { Text("Index now") }
            }
        }

        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AssistChip(onClick = onOpenSearch, label = { Text("Search") }, leadingIcon = {
                            Icon(Icons.Outlined.Search, null, Modifier.size(16.dp))
                        })
                        AssistChip(
                            onClick = { library.indexLibrary() },
                            label = { Text("OCR $ocrCount") },
                            leadingIcon = { Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(16.dp)) }
                        )
                        AssistChip(onClick = { }, label = { Text("Faces $faces") })
                    }
                    Text(
                        "Text recognition (Bangla + English), labels, face grouping and duplicate " +
                            "detection run fully offline on this phone.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (library.indexing.collectAsStateWithLifecycle().value) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!localMode) {
                    FilledTonalButton(
                        onClick = { vault.recover() },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Outlined.Restore, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Recover")
                    }
                }
                FilledTonalButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.weight(1f).height(54.dp),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Text("Settings")
                }
            }
        }
    }
    }
}

@Composable
private fun Metric(label: String, value: String) {
    Column {
        Text(
            value,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onPrimaryContainer
        )
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
        )
    }
}
