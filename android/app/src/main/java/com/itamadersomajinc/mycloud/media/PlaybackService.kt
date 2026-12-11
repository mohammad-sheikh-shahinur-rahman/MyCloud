package com.itamadersomajinc.mycloud.media

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionToken
import com.itamadersomajinc.mycloud.core.model.VaultFile
import com.itamadersomajinc.mycloud.core.model.FileKind
import java.io.File

/** Foreground media session: Media3 owns the media notification and lock-screen controls. */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private lateinit var player: ExoPlayer

    override fun onCreate() {
        super.onCreate()
        player = ExoPlayer.Builder(this).build().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true
            )
            setHandleAudioBecomingNoisy(true)
            repeatMode = Player.REPEAT_MODE_OFF
        }
        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            Intent(this, com.itamadersomajinc.mycloud.MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        session = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivity)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }
}

object PlaybackManager {
    fun connect(context: Context) = MediaController.Builder(
        context,
        SessionToken(context, ComponentName(context, PlaybackService::class.java))
    ).buildAsync()

    fun mediaItem(file: VaultFile, path: String): MediaItem = MediaItem.Builder()
        .setMediaId(file.id)
        .setUri(android.net.Uri.fromFile(File(path)))
        .setMimeType(file.mimeType ?: if (file.kind == FileKind.VIDEO) "video/*" else "audio/*")
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(file.name.substringBeforeLast('.', file.name))
                .setDisplayTitle(file.name)
                .setArtist("MyCloud")
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .build()
        )
        .build()
}
