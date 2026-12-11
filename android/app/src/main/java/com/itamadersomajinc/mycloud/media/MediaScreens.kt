package com.itamadersomajinc.mycloud.media

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.util.Rational
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Audiotrack
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.layout.ContentScale
import androidx.core.content.getSystemService
import coil.compose.AsyncImage
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.media3.ui.TrackSelectionDialogBuilder
import com.itamadersomajinc.mycloud.core.model.FileKind
import com.itamadersomajinc.mycloud.core.model.VaultFile
import com.itamadersomajinc.mycloud.core.util.Format
import com.itamadersomajinc.mycloud.ui.VaultViewModel
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicScreen(vault: VaultViewModel, onPlay: (String) -> Unit) {
    val files by vault.files.collectAsStateWithLifecycle()
    val offline by vault.offlineCopies.collectAsStateWithLifecycle()
    val history by vault.playbackHistory.collectAsStateWithLifecycle()
    val music = files.filter { it.kind == FileKind.AUDIO && !it.isTrashed }
        .sortedByDescending { file -> history.firstOrNull { it.fileId == file.id }?.playedAt ?: 0L }
    Column(Modifier.fillMaxSize()) {
        TopAppBar(title = { Text("Music") })
        if (music.isEmpty()) {
            MediaEmptyState("No music in your MyCloud files yet", "Upload an audio file to build your library.", Icons.Outlined.Audiotrack)
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = 20.dp)) {
                item { Text("Recently played first · ${music.count { file -> history.any { it.fileId == file.id } }}", Modifier.padding(horizontal = 16.dp, vertical = 10.dp), style = MaterialTheme.typography.labelLarge) }
                items(music, key = { it.id }) { file ->
                    MediaFileRow(
                        file = file,
                        isOffline = offline.any { it.fileId == file.id },
                        favorite = file.isFavorite,
                        onFavorite = { vault.toggleFavorite(file) },
                        onPlay = { onPlay(file.id) },
                        onDownload = { vault.makeAvailableOffline(file) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideosScreen(vault: VaultViewModel, onPlay: (String) -> Unit) {
    val files by vault.files.collectAsStateWithLifecycle()
    val offline by vault.offlineCopies.collectAsStateWithLifecycle()
    val videos = files.filter { it.kind == FileKind.VIDEO && !it.isTrashed }
    Column(Modifier.fillMaxSize()) {
        TopAppBar(title = { Text("Videos") })
        if (videos.isEmpty()) {
            MediaEmptyState("No videos in your MyCloud files yet", "Upload a video to watch it here.", Icons.Outlined.VideoLibrary)
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = 20.dp)) {
                items(videos, key = { it.id }) { file ->
                    MediaFileRow(
                        file = file,
                        isOffline = offline.any { it.fileId == file.id },
                        favorite = file.isFavorite,
                        onFavorite = { vault.toggleFavorite(file) },
                        onPlay = { onPlay(file.id) },
                        onDownload = { vault.makeAvailableOffline(file) }
                    )
                }
            }
        }
    }
}

@Composable
private fun MediaFileRow(
    file: VaultFile,
    isOffline: Boolean,
    favorite: Boolean,
    onFavorite: () -> Unit,
    onPlay: () -> Unit,
    onDownload: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium) {
            Icon(
                if (file.kind == FileKind.AUDIO) Icons.Outlined.Audiotrack else Icons.Outlined.VideoLibrary,
                contentDescription = null,
                modifier = Modifier.padding(12.dp).size(24.dp),
                tint = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(file.name, maxLines = 1, style = MaterialTheme.typography.titleSmall)
            Text(
                "${Format.bytes(file.size)} · ${if (isOffline) "Available offline" else "Cloud copy"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(onClick = onFavorite) {
            Icon(if (favorite) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder, contentDescription = "Favorite", tint = if (favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = onDownload, enabled = !isOffline) {
            Icon(Icons.Outlined.CloudDownload, contentDescription = if (isOffline) "Available offline" else "Make available offline")
        }
        IconButton(onClick = onPlay) { Icon(Icons.Outlined.PlayArrow, contentDescription = "Play") }
    }
}

@Composable
private fun MediaEmptyState(title: String, message: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioPlayerScreen(fileId: String, vault: VaultViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val files by vault.files.collectAsStateWithLifecycle()
    val target = files.firstOrNull { it.id == fileId && it.kind == FileKind.AUDIO }
    var player by remember { mutableStateOf<Player?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var duration by remember { mutableLongStateOf(0L) }
    var position by remember { mutableLongStateOf(0L) }
    var speed by remember { mutableFloatStateOf(1f) }
    var artist by remember { mutableStateOf("") }
    var artwork by remember { mutableStateOf<ByteArray?>(null) }
    var showQueue by remember { mutableStateOf(false) }
    val controllerFuture = remember { PlaybackManager.connect(context) }

    DisposableEffect(controllerFuture) {
        controllerFuture.addListener({
            runCatching { controllerFuture.get() }.onSuccess { player = it }
                .onFailure { error = "The media player could not be started on this device." }
        }, context.mainExecutor)
        onDispose { androidx.media3.session.MediaController.releaseFuture(controllerFuture) }
    }

    LaunchedEffect(player, target, files) {
        val p = player ?: return@LaunchedEffect
        val selected = target ?: return@LaunchedEffect
        runCatching {
            val queue = files.filter { it.kind == FileKind.AUDIO && !it.isTrashed }
            val items = ArrayList<androidx.media3.common.MediaItem>()
            var selectedIndex = 0
            for (file in queue) {
                val path = vault.offlinePath(file.id) ?: if (file.id == selected.id) {
                    vault.ensureOfflinePath(file)
                } else null
                if (path != null) {
                    if (file.id == selected.id) selectedIndex = items.size
                    items += PlaybackManager.mediaItem(file, path)
                }
            }
            check(items.isNotEmpty()) { "No playable offline copy" }
            p.setMediaItems(items, selectedIndex, vault.playbackPosition(selected.id))
            p.prepare()
            p.playWhenReady = true
            error = null
        }.onFailure { error = "This audio could not be downloaded or decoded. Check your connection and file format." }
    }

    LaunchedEffect(player) {
        val p = player ?: return@LaunchedEffect
        while (true) {
            position = p.currentPosition.coerceAtLeast(0L)
            duration = p.duration.takeIf { it > 0L } ?: 0L
            val id = p.currentMediaItem?.mediaId
            artist = p.mediaMetadata.artist?.toString().orEmpty()
            artwork = p.mediaMetadata.artworkData
            if (id != null && duration > 0L) vault.recordPlayback(id, position, duration)
            delay(1_000)
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Now playing") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Outlined.ArrowBack, "Back") } },
            actions = { IconButton(onClick = { showQueue = true }) { Icon(Icons.Outlined.QueueMusic, "Queue") } }
        )
        if (player == null && error == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        else if (error != null) MediaEmptyState("Playback unavailable", error!!, Icons.Outlined.Audiotrack)
        else {
            val p = player!!
            Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.extraLarge) {
                    if (artwork != null) {
                        AsyncImage(
                            model = artwork,
                            contentDescription = "Album artwork",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(220.dp)
                        )
                    } else {
                        Icon(Icons.Outlined.Audiotrack, null, Modifier.padding(48.dp).size(84.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
                Spacer(Modifier.height(24.dp))
                Text(p.mediaMetadata.title?.toString() ?: target?.name.orEmpty(), style = MaterialTheme.typography.titleLarge, maxLines = 2)
                Text(artist.ifBlank { target?.name ?: "MyCloud audio" }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(24.dp))
                Slider(
                    value = if (duration > 0) position.toFloat().coerceIn(0f, duration.toFloat()) else 0f,
                    onValueChange = { position = it.toLong() },
                    onValueChangeFinished = { p.seekTo(position) },
                    valueRange = 0f..duration.coerceAtLeast(1L).toFloat()
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(Format.duration(position), style = MaterialTheme.typography.labelSmall)
                    Text(Format.duration(duration), style = MaterialTheme.typography.labelSmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    IconButton(onClick = { p.shuffleModeEnabled = !p.shuffleModeEnabled }) { Icon(Icons.Outlined.Shuffle, "Shuffle", tint = if (p.shuffleModeEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) }
                    IconButton(onClick = { p.seekToPreviousMediaItem() }) { Icon(Icons.Outlined.SkipPrevious, "Previous") }
                    IconButton(onClick = { if (p.isPlaying) p.pause() else p.play() }) {
                        Icon(if (p.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, "Play or pause", Modifier.size(36.dp))
                    }
                    IconButton(onClick = { p.seekToNextMediaItem() }) { Icon(Icons.Outlined.SkipNext, "Next") }
                    IconButton(onClick = { p.repeatMode = (p.repeatMode + 1) % 3 }) { Icon(Icons.Outlined.Repeat, "Repeat", tint = if (p.repeatMode != Player.REPEAT_MODE_OFF) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Speed, null, Modifier.size(18.dp))
                    TextButtonLike(text = "${speed}×") {
                        speed = when (speed) { 1f -> 1.25f; 1.25f -> 1.5f; 1.5f -> 2f; else -> 1f }
                        p.playbackParameters = PlaybackParameters(speed)
                    }
                }
            }
        }
    }
    if (showQueue && player != null) {
        QueueDialog(player!!, onDismiss = { showQueue = false })
    }
}

@Composable
private fun QueueDialog(player: Player, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Play queue") },
        text = {
            Column {
                for (index in 0 until player.mediaItemCount) {
                    val item = player.getMediaItemAt(index)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            item.mediaMetadata.title?.toString() ?: "Track ${index + 1}",
                            Modifier.weight(1f).clickable { player.seekTo(index, 0L); player.play(); onDismiss() },
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1
                        )
                        IconButton(onClick = { if (player.mediaItemCount > 1) player.removeMediaItem(index) }) {
                            Icon(Icons.Outlined.Close, "Remove from queue")
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoPlayerScreen(fileId: String, vault: VaultViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val files by vault.files.collectAsStateWithLifecycle()
    val target = files.firstOrNull { it.id == fileId && it.kind == FileKind.VIDEO }
    var player by remember { mutableStateOf<Player?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var brightness by remember { mutableFloatStateOf(0.65f) }
    var volume by remember { mutableFloatStateOf(0.7f) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var speed by remember { mutableFloatStateOf(1f) }
    val controllerFuture = remember { PlaybackManager.connect(context) }

    DisposableEffect(context) {
        val activity = context.findActivity()
        val previous = activity?.requestedOrientation
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
        onDispose { if (previous != null) activity?.requestedOrientation = previous }
    }

    DisposableEffect(controllerFuture) {
        controllerFuture.addListener({
            runCatching { controllerFuture.get() }.onSuccess { player = it }
                .onFailure { error = "The media player could not be started on this device." }
        }, context.mainExecutor)
        onDispose { androidx.media3.session.MediaController.releaseFuture(controllerFuture) }
    }

    LaunchedEffect(player, target) {
        val p = player ?: return@LaunchedEffect
        val file = target ?: return@LaunchedEffect
        runCatching {
            val path = vault.ensureOfflinePath(file)
            p.setMediaItem(PlaybackManager.mediaItem(file, path), vault.playbackPosition(file.id))
            p.prepare()
            p.playWhenReady = true
            error = null
        }.onFailure { error = "This video couldn't be played. The device may not support its codec; try another format or download again." }
    }

    LaunchedEffect(player) {
        val p = player ?: return@LaunchedEffect
        while (true) {
            position = p.currentPosition.coerceAtLeast(0L)
            duration = p.duration.takeIf { it > 0L } ?: 0L
            if (duration > 0L) vault.recordPlayback(fileId, position, duration)
            delay(4_000)
        }
    }

    DisposableEffect(context) {
        val activity = context.findActivity()
        val previousBrightness = activity?.window?.attributes?.screenBrightness
        onDispose {
            if (activity != null && previousBrightness != null) {
                activity.window.attributes = activity.window.attributes.apply { screenBrightness = previousBrightness }
            }
        }
    }
    LaunchedEffect(brightness) {
        val activity = context.findActivity()
        if (activity != null) activity.window.attributes = activity.window.attributes.apply { screenBrightness = brightness }
    }
    LaunchedEffect(volume) {
        context.getSystemService<AudioManager>()?.let {
            val max = it.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            it.setStreamVolume(AudioManager.STREAM_MUSIC, (max * volume).toInt().coerceIn(0, max), 0)
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(target?.name ?: "Video") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Outlined.ArrowBack, "Back") } },
            actions = {
                IconButton(onClick = {
                    val p = player ?: return@IconButton
                    speed = when (speed) { 1f -> 1.25f; 1.25f -> 1.5f; 1.5f -> 2f; else -> 1f }
                    p.setPlaybackParameters(PlaybackParameters(speed))
                }) { Text("${speed}×") }
                IconButton(onClick = {
                    val p = player ?: return@IconButton
                    TrackSelectionDialogBuilder(context, "Audio track", p, C.TRACK_TYPE_AUDIO).build().show()
                }) { Text("A") }
                IconButton(onClick = {
                    val p = player ?: return@IconButton
                    TrackSelectionDialogBuilder(context, "Subtitles", p, C.TRACK_TYPE_TEXT).build().show()
                }) { Text("CC") }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    IconButton(onClick = {
                        context.findActivity()?.enterPictureInPictureMode(
                            PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build()
                        )
                    }) { Text("PiP") }
                }
            }
        )
        if (player == null && error == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        else if (error != null) MediaEmptyState("Video unavailable", error!!, Icons.Outlined.VideoLibrary)
        else {
            val p = player!!
            Box(Modifier.weight(1f).fillMaxWidth().background(Color.Black)) {
                AndroidView(
                    factory = { ctx -> PlayerView(ctx).apply { player = p; useController = true; keepScreenOn = true } },
                    update = { it.player = p },
                    modifier = Modifier.fillMaxSize()
                )
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text(target?.name.orEmpty(), style = MaterialTheme.typography.titleSmall, maxLines = 1)
                Text(
                    "${Format.duration(position)} / ${Format.duration(duration)} · ${p.videoSize.width}×${p.videoSize.height} · ${speed}×",
                    style = MaterialTheme.typography.bodySmall
                )
                Slider(
                    value = if (duration > 0) position.toFloat().coerceIn(0f, duration.toFloat()) else 0f,
                    onValueChange = { position = it.toLong() },
                    onValueChangeFinished = { p.seekTo(position) },
                    valueRange = 0f..duration.coerceAtLeast(1L).toFloat()
                )
                Text("Brightness", style = MaterialTheme.typography.labelSmall)
                Slider(value = brightness, onValueChange = { brightness = it }, valueRange = 0.05f..1f)
                Text("Volume", style = MaterialTheme.typography.labelSmall)
                Slider(value = volume, onValueChange = { volume = it }, valueRange = 0f..1f)
            }
        }
    }
}

@Composable
private fun TextButtonLike(text: String, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick) { Text(text) }
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is android.content.ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
