package com.itamadersomajinc.mycloud.ui.files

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.itamadersomajinc.mycloud.core.model.FileKind
import com.itamadersomajinc.mycloud.core.util.Format
import com.itamadersomajinc.mycloud.ui.VaultViewModel
import com.itamadersomajinc.mycloud.ui.components.EmptyState
import com.itamadersomajinc.mycloud.ui.components.ProgressBlock

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultFileScreen(
    fileId: String,
    vault: VaultViewModel,
    onBack: () -> Unit,
    onOpenPreview: (String) -> Unit
) {
    val files by vault.files.collectAsStateWithLifecycle()
    val verifying by vault.verifying.collectAsStateWithLifecycle()
    val report by vault.lastVerify.collectAsStateWithLifecycle()
    val download by vault.download.collectAsStateWithLifecycle()
    val offlineCopies by vault.offlineCopies.collectAsStateWithLifecycle()
    val isOffline = offlineCopies.any { it.fileId == fileId }
    val file = files.firstOrNull { it.id == fileId }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(file?.name ?: "File", fontWeight = FontWeight.SemiBold, maxLines = 1)
            },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.Outlined.ArrowBack, contentDescription = "Back")
                }
            },
            actions = {
                file?.let {
                    IconButton(onClick = { vault.toggleFavorite(it) }) {
                        Icon(
                            if (it.isFavorite) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = "Favorite"
                        )
                    }
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
        )

        if (file == null) {
            EmptyState(
                icon = Icons.Outlined.Verified,
                title = "File not found",
                message = "This file may have been deleted."
            )
            return@Column
        }

        download?.let {
            ProgressBlock(
                title = it.fileName,
                fraction = if (it.bytesTotal > 0) (it.bytesDone.toFloat() / it.bytesTotal) else 0f,
                detail = "Downloading ${Format.bytes(it.bytesDone)} / ${Format.bytes(it.bytesTotal)}"
            )
        }

        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(20.dp)) {
                        Icon(
                            kindIcon(file.kind),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        InfoRow("Size", Format.bytes(file.size))
                        InfoRow("Chunks", "${file.chunks.size}")
                        InfoRow("Type", file.mimeType ?: file.kind.name.lowercase())
                        InfoRow("Encryption", if (file.encrypted) "AES-256-GCM" else "none")
                        InfoRow("Compression", if (file.compressed) "Zstandard" else "none")
                        InfoRow("Created", Format.dateTime(file.createdAt))
                        InfoRow("Modified", Format.dateTime(file.modifiedAt))
                        InfoRow(
                            "Storage",
                            if (file.channelId == 0L) "On this device" else "Telegram channel"
                        )
                        if (file.channelId != 0L) {
                            InfoRow("Channel", file.channelId.toString())
                            InfoRow("Metadata msg", file.metadataMessageId.toString())
                        }
                        InfoRow("BLAKE3", file.hash.take(32) + "…")
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledTonalButton(
                        onClick = { onOpenPreview(file.id) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.CloudDownload, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Open")
                    }
                    FilledTonalButton(
                        onClick = { vault.share(file) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.Share, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Share")
                    }
                }
            }

            item {
                FilledTonalButton(
                    onClick = {
                        if (isOffline) vault.removeOfflineCopy(file) else vault.makeAvailableOffline(file)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = download == null
                ) {
                    Icon(Icons.Outlined.CloudDownload, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isOffline) "Remove offline copy" else "Make available offline")
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { vault.verify(file) },
                        enabled = !verifying,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (verifying) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Outlined.Verified, null, Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text("Verify")
                    }
                    FilledTonalButton(
                        onClick = { vault.delete(file) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.Delete, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (file.channelId == 0L) "Delete from device" else "Delete")
                    }
                }
            }

            report?.takeIf { it.fileId == file.id }?.let { r ->
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (r.ok) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Text(
                                if (r.ok) "All ${r.chunksChecked} chunk(s) verified" else
                                    "${r.chunksFailed} of ${r.chunksChecked} chunk(s) failed",
                                style = MaterialTheme.typography.titleSmall
                            )
                            r.details.take(6).forEach {
                                Text(it, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }

            item { Text("Chunks", style = MaterialTheme.typography.titleMedium) }

            items(file.chunks.sortedBy { it.index }) { chunk ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "#${chunk.index + 1}",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.width(42.dp)
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            "message ${chunk.messageId} · file ${chunk.fileId}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "${Format.bytes(chunk.size)} at offset ${chunk.offset}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        if (chunk.uploaded) "✔" else "…",
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, maxLines = 1)
    }
}
