package com.itamadersomajinc.mycloud.ui.sync

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.itamadersomajinc.mycloud.core.data.db.SyncFolderEntity
import com.itamadersomajinc.mycloud.core.util.Format
import com.itamadersomajinc.mycloud.ui.FolderSyncViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderSyncScreen(viewModel: FolderSyncViewModel) {
    val context = LocalContext.current
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            val name = DocumentFile.fromTreeUri(context, uri)?.name ?: "Selected folder"
            viewModel.addFolder(uri, name)
        }
    }

    Scaffold(topBar = { TopAppBar(title = { Text("Folder Sync", fontWeight = FontWeight.SemiBold) }) }) { insets ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(insets),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text("Back up selected folders", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Choose folders with Android's folder picker. Android only grants access to folders you select; MyCloud never assumes access to the whole device.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(12.dp))
                        FilledTonalButton(onClick = { picker.launch(null) }) {
                            Icon(Icons.Outlined.Add, null)
                            Text("Add device folder")
                        }
                    }
                }
            }
            if (folders.isNotEmpty()) {
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = viewModel::selectAll, modifier = Modifier.weight(1f)) { Text("Select all") }
                        OutlinedButton(onClick = viewModel::deselectAll, modifier = Modifier.weight(1f)) { Text("Deselect all") }
                    }
                }
                item { Text("${folders.count { it.enabled }} of ${folders.size} selected folders active", style = MaterialTheme.typography.labelLarge) }
                items(folders, key = { it.treeUri }) { folder ->
                    FolderCard(
                        folder = folder,
                        onUpdate = viewModel::update,
                        onSync = { viewModel.syncNow(folder) },
                        onRemove = { viewModel.remove(folder) }
                    )
                }
            } else {
                item {
                    Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Outlined.Folder, null, tint = MaterialTheme.colorScheme.primary)
                        Text("No folders selected", style = MaterialTheme.typography.titleMedium)
                        Text("Add one or more folders to start a backup.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderCard(
    folder: SyncFolderEntity,
    onUpdate: (SyncFolderEntity) -> Unit,
    onSync: () -> Unit,
    onRemove: () -> Unit
) {
    Card {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Folder, null, tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text(folder.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(folderPath(folder.treeUri), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    Text("${folder.mode} · ${folder.status.lowercase().replace('_', ' ')}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = folder.enabled, onCheckedChange = { onUpdate(folder.copy(enabled = it)) })
            }
            Text("Last sync: ${if (folder.lastSyncAt == 0L) "Never" else Format.relative(folder.lastSyncAt)}", style = MaterialTheme.typography.bodySmall)
            Text("Sync mode", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onUpdate(folder.copy(mode = "BACKUP")) }) { Text("Backup mode") }
                OutlinedButton(onClick = { onUpdate(folder.copy(mode = "MANUAL", automatic = false)) }) { Text("Manual only") }
            }
            FolderToggle("Automatic background backup", folder.automatic && folder.mode != "MANUAL", { onUpdate(folder.copy(automatic = it, mode = if (it) "BACKUP" else folder.mode)) })
            FolderToggle("Wi-Fi only", folder.wifiOnly, { onUpdate(folder.copy(wifiOnly = it)) })
            FolderToggle("Charging only", folder.chargingOnly, { onUpdate(folder.copy(chargingOnly = it)) })
            FolderToggle("Include subfolders", folder.includeSubfolders, { onUpdate(folder.copy(includeSubfolders = it)) })
            FolderToggle("Photos", folder.syncPhotos, { onUpdate(folder.copy(syncPhotos = it)) })
            FolderToggle("Videos", folder.syncVideos, { onUpdate(folder.copy(syncVideos = it)) })
            FolderToggle("Audio", folder.syncAudio, { onUpdate(folder.copy(syncAudio = it)) })
            FolderToggle("Documents and other files", folder.syncDocuments, { onUpdate(folder.copy(syncDocuments = it)) })
            FolderToggle("Duplicate detection", folder.duplicateDetection, { onUpdate(folder.copy(duplicateDetection = it)) })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = onSync, enabled = folder.enabled, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Outlined.Sync, null)
                    Text("Sync now")
                }
                OutlinedButton(onClick = onRemove) { Text("Remove") }
            }
        }
    }
}

@Composable
private fun FolderToggle(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun folderPath(rawUri: String): String = runCatching {
    val uri = android.net.Uri.parse(rawUri)
    val docId = android.provider.DocumentsContract.getTreeDocumentId(uri)
    val decoded = android.net.Uri.decode(docId)
    val split = decoded.indexOf(':')
    if (split >= 0) "${decoded.substring(0, split)}/${decoded.substring(split + 1)}" else decoded
}.getOrDefault("Selected device folder")
