package com.itamadersomajinc.mycloud.ui.files

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.itamadersomajinc.mycloud.core.model.FileKind
import com.itamadersomajinc.mycloud.core.model.UploadProgress
import com.itamadersomajinc.mycloud.core.model.VaultFile
import com.itamadersomajinc.mycloud.core.util.Format
import com.itamadersomajinc.mycloud.ui.VaultViewModel
import com.itamadersomajinc.mycloud.ui.components.EmptyState
import com.itamadersomajinc.mycloud.ui.components.ProgressBlock
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesScreen(
    vault: VaultViewModel,
    onOpenFile: (String) -> Unit,
    onOpenOffline: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenStorage: () -> Unit,
    localMode: Boolean = false
) {
    val context = LocalContext.current
    val files by vault.files.collectAsStateWithLifecycle()
    val uploads by vault.uploads.collectAsStateWithLifecycle()
    val offlineCopies by vault.offlineCopies.collectAsStateWithLifecycle()
    val offlineIds = offlineCopies.map { it.fileId }.toSet()
    val message by vault.message.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var filter by remember { mutableStateOf<FileKind?>(null) }
    var search by remember { mutableStateOf("") }
    var pendingDownload by remember { mutableStateOf<VaultFile?>(null) }
    var menuFor by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            vault.clearMessage()
        }
    }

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

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val file = pendingDownload
        pendingDownload = null
        if (uri != null && file != null) vault.downloadTo(file, uri)
    }

    val filtered = files.filter { file ->
        (filter == null || file.kind == filter) &&
            (search.isBlank() || file.name.contains(search, ignoreCase = true))
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { picker.launch(arrayOf("*/*")) },
                icon = { Icon(Icons.Outlined.CloudUpload, null) },
                text = { Text(if (localMode) "Import" else "Upload") }
            )
        },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Files", fontWeight = FontWeight.SemiBold)
                        Text(
                            "${files.size} encrypted file(s)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onOpenOffline) { Icon(Icons.Outlined.Verified, "Offline files") }
                    IconButton(onClick = onOpenDownloads) { Icon(Icons.Outlined.CloudDownload, "Downloads") }
                    IconButton(onClick = onOpenStorage) { Icon(Icons.Outlined.Storage, "Storage manager") }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { insets ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(insets)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = filter == null,
                    onClick = { filter = null },
                    label = { Text("All") }
                )
                FilterChip(
                    selected = filter == FileKind.PHOTO,
                    onClick = { filter = FileKind.PHOTO },
                    label = { Text("Photos") }
                )
                FilterChip(
                    selected = filter == FileKind.VIDEO,
                    onClick = { filter = FileKind.VIDEO },
                    label = { Text("Videos") }
                )
                FilterChip(
                    selected = filter == FileKind.DOCUMENT,
                    onClick = { filter = FileKind.DOCUMENT },
                    label = { Text("Docs") }
                )
            }

            if (uploads.isNotEmpty()) {
                uploads.forEach { progress: UploadProgress ->
                    ProgressBlock(
                        title = progress.fileName,
                        fraction = progress.fraction,
                        detail = "${progress.phase.name.lowercase().replaceFirstChar { it.uppercase() }}" +
                            " · chunk ${progress.chunkIndex + 1}/${progress.chunkCount}"
                    )
                }
            }

            if (filtered.isEmpty()) {
                EmptyState(
                    icon = Icons.Outlined.Folder,
                    title = if (files.isEmpty()) "No files yet" else "No matches",
                    message = if (files.isEmpty()) {
                        if (localMode) {
                            "Import any file — photos, videos, documents or archives. " +
                                "Chunks are compressed, encrypted and kept on this device."
                        } else {
                            "Upload any file — photos, videos, documents or archives. " +
                                "Chunks are compressed, encrypted and sent to your private Telegram channel."
                        }
                    } else "Try a different filter or clear the search."
                )
            } else {
                LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                    items(filtered, key = { it.id }) { file ->
                        FileRow(
                            file = file,
                            offline = file.id in offlineIds,
                            menuOpen = menuFor == file.id,
                            onOpenMenu = { menuFor = if (menuFor == file.id) null else file.id },
                            onOpen = { onOpenFile(file.id) },
                            onFavorite = { vault.toggleFavorite(file) },
                            onToggleOffline = { if (file.id in offlineIds) vault.removeOfflineCopy(file) else vault.makeAvailableOffline(file) },
                            onDownload = {
                                pendingDownload = file
                                saveLauncher.launch(file.name)
                                menuFor = null
                            },
                            onShare = {
                                menuFor = null
                                vault.share(file)
                            },
                            onVerify = {
                                menuFor = null
                                vault.verify(file)
                            },
                            onDelete = {
                                menuFor = null
                                vault.delete(file)
                            },
                            local = file.channelId == 0L
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FileRow(
    file: VaultFile,
    offline: Boolean,
    menuOpen: Boolean,
    onOpenMenu: () -> Unit,
    onOpen: () -> Unit,
    onFavorite: () -> Unit,
    onToggleOffline: () -> Unit,
    onDownload: () -> Unit,
    onShare: () -> Unit,
    onVerify: () -> Unit,
    onDelete: () -> Unit,
    local: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.size(46.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(kindIcon(file.kind), contentDescription = null)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                file.name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                buildString {
                    append(Format.bytes(file.size))
                    append(" · ")
                    append("${file.chunks.size} chunk(s)")
                    if (file.compressed) append(" · zstd")
                    append(" · ")
                    append(Format.relative(file.createdAt))
                    if (offline) append(" · Available offline")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(onClick = onFavorite) {
            Icon(
                if (file.isFavorite) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder,
                contentDescription = "Favorite",
                tint = if (file.isFavorite) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Box {
            IconButton(onClick = onOpenMenu) {
                Icon(Icons.Outlined.MoreVert, contentDescription = "More")
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = onOpenMenu) {
                DropdownMenuItem(
                    text = { Text(if (offline) "Remove offline copy" else "Make available offline") },
                    leadingIcon = { Icon(Icons.Outlined.CloudDownload, null) },
                    onClick = onToggleOffline
                )
                DropdownMenuItem(
                    text = { Text("Save a copy…") },
                    leadingIcon = { Icon(Icons.Outlined.CloudDownload, null) },
                    onClick = onDownload
                )
                DropdownMenuItem(
                    text = { Text("Export & share") },
                    leadingIcon = { Icon(Icons.Outlined.Share, null) },
                    onClick = onShare
                )
                DropdownMenuItem(
                    text = { Text("Verify integrity") },
                    leadingIcon = { Icon(Icons.Outlined.Verified, null) },
                    onClick = onVerify
                )
                DropdownMenuItem(
                    text = { Text(if (local) "Delete from this device" else "Delete from Telegram & vault") },
                    leadingIcon = { Icon(Icons.Outlined.Delete, null) },
                    onClick = onDelete
                )
            }
        }
    }
}

fun kindIcon(kind: FileKind) = when (kind) {
    FileKind.PHOTO -> Icons.Outlined.Image
    FileKind.VIDEO -> Icons.Outlined.Videocam
    FileKind.AUDIO -> Icons.Outlined.AudioFile
    FileKind.DOCUMENT -> Icons.Outlined.Description
    FileKind.ARCHIVE -> Icons.Outlined.Archive
    FileKind.OTHER -> Icons.Outlined.Folder
}
