package com.itamadersomajinc.mycloud.core.data.vault

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Resolves `content://` media into a real file inside app storage. */
class FileStaging(private val context: Context) {

    data class StagedFile(val file: File, val displayName: String, val mimeType: String?, val size: Long)

    val workDir: File = File(context.filesDir, "vault/work").apply { mkdirs() }

    val chunkDir: File = File(context.filesDir, "vault/chunks").apply { mkdirs() }

    suspend fun stage(uri: Uri, preferredName: String? = null): StagedFile = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        var name = preferredName
        var size = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { c ->
                if (c.moveToFirst()) {
                    name = name ?: c.getString(0)
                    size = c.getLong(1)
                }
            }
        val mime = resolver.getType(uri)
        val safeName = (name ?: "file_${System.currentTimeMillis()}")
            .substringAfterLast('/')
            .replace(Regex("[^A-Za-z0-9._\\- ]"), "_")
        val target = File(workDir, "${System.currentTimeMillis()}_$safeName")
        val copied = resolver.openInputStream(uri)?.use { input ->
            FileOutputStream(target).use { output -> input.copyTo(output, 256 * 1024) }
        } ?: throw IllegalStateException("Cannot read the selected file")
        StagedFile(target, safeName, mime, if (size > 0) size else copied)
    }

    suspend fun stagePath(path: String): StagedFile = withContext(Dispatchers.IO) {
        val src = File(path)
        require(src.isFile) { "File not found: $path" }
        StagedFile(src, src.name, null, src.length())
    }

    fun cleanup(file: File) {
        runCatching { file.delete() }
    }
}
