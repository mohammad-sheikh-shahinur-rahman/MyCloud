package com.itamadersomajinc.mycloud.core.data.media

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.itamadersomajinc.mycloud.core.model.AlbumSummary
import com.itamadersomajinc.mycloud.core.model.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Reads the device gallery through MediaStore (no custom media database, no
 * mock data). Videos are only queried when the caller asks for them so the
 * photos tab stays fast on large libraries.
 */
class MediaStoreRepository(private val context: Context) {

    suspend fun photos(limit: Int = 5000): List<MediaItem> = query(
        collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
        isVideo = false,
        limit = limit
    )

    suspend fun videos(limit: Int = 2000): List<MediaItem> = query(
        collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
        isVideo = true,
        limit = limit
    )

    suspend fun allMedia(includeVideos: Boolean = true, limit: Int = 8000): List<MediaItem> =
        withContext(Dispatchers.IO) {
            val photos = photos(limit)
            if (!includeVideos) photos
            else (photos + videos(limit)).sortedByDescending { it.sortDateMs }
        }

    suspend fun albums(): List<AlbumSummary> = withContext(Dispatchers.IO) {
        val items = allMedia(includeVideos = true)
        items.groupBy { it.bucketId }
            .map { (bucketId, list) ->
                val cover = list.maxByOrNull { it.sortDateMs }
                AlbumSummary(
                    bucketId = bucketId,
                    name = list.first().bucketName.ifBlank { "Unnamed album" },
                    itemCount = list.size,
                    coverUri = cover?.uri
                )
            }
            .sortedByDescending { it.itemCount }
    }

    suspend fun itemForUri(uri: Uri): MediaItem? = withContext(Dispatchers.IO) {
        val isVideo = uri.toString().contains("video", ignoreCase = true)
        val collection = if (isVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val projection = projection(isVideo)
        context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) row(cursor, isVideo, uri) else null
        }
    }

    private suspend fun query(collection: Uri, isVideo: Boolean, limit: Int): List<MediaItem> =
        withContext(Dispatchers.IO) {
            val projection = projection(isVideo)
            val sort = "${MediaStore.MediaColumns.DATE_ADDED} DESC"
            val out = ArrayList<MediaItem>(minOf(limit, 512))
            context.contentResolver.query(collection, projection, null, null, sort)?.use { cursor ->
                val idIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                while (cursor.moveToNext() && out.size < limit) {
                    val id = cursor.getLong(idIndex)
                    val uri = ContentUris.withAppendedId(collection, id)
                    out += row(cursor, isVideo, uri)
                }
            }
            out
        }

    private fun projection(isVideo: Boolean): Array<String> {
        val base = mutableListOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.WIDTH,
            MediaStore.MediaColumns.HEIGHT,
            MediaStore.Images.Media.BUCKET_ID,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME
        )
        if (isVideo) base += MediaStore.Video.Media.DURATION
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            base += MediaStore.MediaColumns.RELATIVE_PATH
        } else {
            @Suppress("DEPRECATION")
            base += MediaStore.MediaColumns.DATA
        }
        if (!isVideo) base += MediaStore.Images.Media.DATE_TAKEN
        return base.toTypedArray()
    }

    private fun row(cursor: android.database.Cursor, isVideo: Boolean, uri: Uri): MediaItem {
        fun str(name: String): String =
            cursor.getColumnIndex(name).takeIf { it >= 0 }?.let { if (cursor.isNull(it)) "" else cursor.getString(it) } ?: ""

        fun long(name: String): Long =
            cursor.getColumnIndex(name).takeIf { it >= 0 }?.let { if (cursor.isNull(it)) 0L else cursor.getLong(it) } ?: 0L

        fun int(name: String): Int = long(name).toInt()

        val name = str(MediaStore.MediaColumns.DISPLAY_NAME)
        val mime = str(MediaStore.MediaColumns.MIME_TYPE)
        val dateAddedSec = long(MediaStore.MediaColumns.DATE_ADDED)
        val taken = if (!isVideo) long(MediaStore.Images.Media.DATE_TAKEN) else 0L
        val path = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            str(MediaStore.MediaColumns.RELATIVE_PATH)
        } else {
            @Suppress("DEPRECATION")
            str(MediaStore.MediaColumns.DATA).substringBeforeLast('/', "")
        }

        return MediaItem(
            id = long(MediaStore.MediaColumns._ID),
            uri = uri,
            name = name,
            mimeType = mime.ifBlank { if (isVideo) "video/*" else "image/*" },
            sizeBytes = long(MediaStore.MediaColumns.SIZE),
            dateAddedMs = dateAddedSec * 1000L,
            dateTakenMs = taken,
            bucketId = str(MediaStore.Images.Media.BUCKET_ID),
            bucketName = str(MediaStore.Images.Media.BUCKET_DISPLAY_NAME),
            relativePath = path,
            width = int(MediaStore.MediaColumns.WIDTH),
            height = int(MediaStore.MediaColumns.HEIGHT),
            durationMs = if (isVideo) long(MediaStore.Video.Media.DURATION) else 0L,
            isVideo = isVideo
        )
    }
}
