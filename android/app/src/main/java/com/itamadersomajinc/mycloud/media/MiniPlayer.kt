package com.itamadersomajinc.mycloud.media

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import kotlinx.coroutines.delay

@Composable
fun PlaybackMiniPlayer(onOpen: (String, Boolean) -> Unit) {
    val context = LocalContext.current
    val future = remember { PlaybackManager.connect(context) }
    var player by remember { mutableStateOf<Player?>(null) }
    var mediaId by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var playing by remember { mutableStateOf(false) }
    var isVideo by remember { mutableStateOf(false) }
    DisposableEffect(future) {
        future.addListener({ runCatching { future.get() }.onSuccess { player = it } }, androidx.core.content.ContextCompat.getMainExecutor(context))
        onDispose { MediaController.releaseFuture(future) }
    }
    LaunchedEffect(player) {
        val p = player ?: return@LaunchedEffect
        while (true) {
            mediaId = p.currentMediaItem?.mediaId.orEmpty()
            isVideo = p.currentMediaItem?.localConfiguration?.mimeType?.startsWith("video/") == true
            title = p.mediaMetadata.title?.toString() ?: "MyCloud audio"
            playing = p.isPlaying
            delay(700)
        }
    }
    if (player != null && mediaId.isNotBlank()) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, tonalElevation = 2.dp) {
            Row(
                Modifier.fillMaxWidth().clickable { onOpen(mediaId, isVideo) }.padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                    Text("Playing from MyCloud", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.size(4.dp))
                IconButton(onClick = { if (player?.isPlaying == true) player?.pause() else player?.play() }) {
                    Icon(if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, contentDescription = if (playing) "Pause" else "Play")
                }
            }
        }
    }
}
