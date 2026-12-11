package com.itamadersomajinc.mycloud.ui.storage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.itamadersomajinc.mycloud.core.model.FileKind
import com.itamadersomajinc.mycloud.core.model.VaultFile
import com.itamadersomajinc.mycloud.core.util.Format
import com.itamadersomajinc.mycloud.ui.FolderSyncViewModel
import com.itamadersomajinc.mycloud.ui.VaultViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfflineFilesScreen(
    vault: VaultViewModel,
    onBack: () -> Unit,
    onPlayAudio: (String) -> Unit,
    onPlayVideo: (String) -> Unit
) {
    val files by vault.files.collectAsStateWithLifecycle()
    val copies by vault.offlineCopies.collectAsStateWithLifecycle()
    val offlineFiles = copies.mapNotNull { copy -> files.firstOrNull { it.id == copy.fileId }?.let { it to copy } }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Offline files") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Outlined.ArrowBack, "Back") } }
        )
    }) { insets ->
        if (offlineFiles.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(insets).padding(28.dp), verticalArrangement = Arrangement.Center) {
                Icon(Icons.Outlined.CloudDownload, null, tint = MaterialTheme.colorScheme.primary)
                Text("No offline copies yet", style = MaterialTheme.typography.titleMedium)
                Text("Open a cloud file and choose Make available offline. Removing a local copy never deletes its cloud original.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else LazyColumn(Modifier.fillMaxSize().padding(insets), contentPadding = PaddingValues(12.dp)) {
            items(offlineFiles, key = { it.first.id }) { (file, copy) ->
                Card(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                    Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(file.name, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                            Text("${Format.bytes(copy.byteSize)} · verified BLAKE3 · ${Format.date(copy.downloadedAt)}", style = MaterialTheme.typography.bodySmall)
                            if (copy.resumePositionMs > 0) Text("Resume at ${Format.duration(copy.resumePositionMs)}", style = MaterialTheme.typography.labelSmall)
                        }
                        if (file.kind == FileKind.AUDIO) FilledTonalButton(onClick = { onPlayAudio(file.id) }) { Text("Play") }
                        if (file.kind == FileKind.VIDEO) FilledTonalButton(onClick = { onPlayVideo(file.id) }) { Text("Play") }
                        IconButton(onClick = { vault.removeOfflineCopy(file) }) { Icon(Icons.Outlined.Delete, "Remove offline copy") }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageManagerScreen(vault: VaultViewModel, foldersVm: FolderSyncViewModel, onBack: () -> Unit) {
    val files by vault.files.collectAsStateWithLifecycle()
    val copies by vault.offlineCopies.collectAsStateWithLifecycle()
    val folders by foldersVm.folders.collectAsStateWithLifecycle()
    val offlineIds = copies.map { it.fileId }.toSet()
    val localBytes = copies.sumOf { it.byteSize }
    val cloudBytes = files.sumOf { it.size }
    val activeUploads by vault.uploads.collectAsStateWithLifecycle()
    val downloadJobs by vault.downloadJobs.collectAsStateWithLifecycle()
    val activeDownloads = downloadJobs.count { it.state == androidx.work.WorkInfo.State.RUNNING || it.state == androidx.work.WorkInfo.State.ENQUEUED }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Storage manager") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Outlined.ArrowBack, "Back") } }
        )
    }) { insets ->
        LazyColumn(Modifier.fillMaxSize().padding(insets), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { StorageCard("Cloud", "${files.size} files", "${Format.bytes(cloudBytes)} stored in your Telegram channel") }
            item { StorageCard("Local offline copies", "${copies.size} files", "${Format.bytes(localBytes)} stored privately on this device") }
            listOf(FileKind.PHOTO, FileKind.VIDEO, FileKind.AUDIO, FileKind.DOCUMENT).forEach { kind ->
                val cloud = files.filter { it.kind == kind }
                val local = cloud.filter { it.id in offlineIds }
                item { StorageCard(kind.name.lowercase().replaceFirstChar { it.uppercase() }, "${cloud.size} cloud · ${local.size} offline", "${Format.bytes(cloud.sumOf { it.size })} cloud · ${Format.bytes(local.sumOf { it.size })} local") }
            }
            item { StorageCard("Transfers", "${activeUploads.size} uploads · $activeDownloads downloads", "Progress reflects active WorkManager and Telegram transfers") }
            item { StorageCard("Folder sync", "${folders.count { it.enabled }} enabled of ${folders.size}", "${folders.count { it.status == "FAILED" || it.status == "PARTIAL" }} need attention") }
        }
    }
}

@Composable
private fun StorageCard(title: String, value: String, detail: String) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(4.dp))
            Text(value, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadManagerScreen(vault: VaultViewModel, onBack: () -> Unit) {
    val jobs by vault.downloadJobs.collectAsStateWithLifecycle()
    val files by vault.files.collectAsStateWithLifecycle()
    val byId = files.associateBy { it.id }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Downloads") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Outlined.ArrowBack, "Back") } }
        )
    }) { insets ->
        val visible = jobs.filter { it.state != androidx.work.WorkInfo.State.SUCCEEDED }
        if (visible.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(insets).padding(24.dp), verticalArrangement = Arrangement.Center) {
                Icon(Icons.Outlined.CloudDownload, null, tint = MaterialTheme.colorScheme.primary)
                Text("No active downloads", style = MaterialTheme.typography.titleMedium)
                Text("Offline downloads and retries will appear here.", style = MaterialTheme.typography.bodySmall)
            }
        } else LazyColumn(Modifier.fillMaxSize().padding(insets), contentPadding = PaddingValues(16.dp)) {
            items(visible, key = { it.id.toString() }) { work ->
                val fileId = work.progress.getString("file_id")
                    ?: work.outputData.getString("file_id")
                    ?: work.tags.firstOrNull { it.startsWith("mycloud.offline.download.") }
                        ?.substringAfter("mycloud.offline.download.").orEmpty()
                val file = byId[fileId]
                val done = work.progress.getLong("bytes_done", 0L)
                val total = work.progress.getLong("bytes_total", 0L)
                Card(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Text(file?.name ?: "Media download", style = MaterialTheme.typography.titleSmall)
                        Text("${work.state.name.lowercase()} · ${Format.bytes(done)} / ${Format.bytes(total)}", style = MaterialTheme.typography.bodySmall)
                        if (work.state == androidx.work.WorkInfo.State.RUNNING && total > 0) {
                            androidx.compose.material3.LinearProgressIndicator(progress = { (done.toFloat() / total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (file != null && work.state == androidx.work.WorkInfo.State.FAILED) {
                                FilledTonalButton(onClick = { vault.retryOfflineDownload(file) }) {
                                    Icon(Icons.Outlined.Refresh, null)
                                    Text("Retry")
                                }
                            }
                            if (work.state == androidx.work.WorkInfo.State.RUNNING || work.state == androidx.work.WorkInfo.State.ENQUEUED) {
                                FilledTonalButton(onClick = { vault.cancelOfflineDownload(fileId) }) {
                                    Icon(Icons.Outlined.Close, null)
                                    Text("Cancel")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
