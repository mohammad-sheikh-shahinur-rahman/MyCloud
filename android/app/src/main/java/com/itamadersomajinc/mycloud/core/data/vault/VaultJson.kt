package com.itamadersomajinc.mycloud.core.data.vault

import com.itamadersomajinc.mycloud.core.model.ChunkRef
import com.itamadersomajinc.mycloud.core.model.VaultFile
import org.json.JSONArray
import org.json.JSONObject

/**
 * Byte-compatible JSON codec for the desktop vault format.
 *
 * Desktop reference: `src/models/file_metadata.hpp` (FileMetadata / ChunkInfo)
 * and `src/models/vault_index.hpp` (VaultIndex). Android writes the same field
 * names so a channel created on desktop opens on Android and vice versa.
 */
object VaultJson {

    const val INDEX_VERSION_FIELD = "version"

    fun encodeFile(file: VaultFile, metadataMessageId: Long): String {
        val root = JSONObject()
        root.put("id", file.id)
        root.put("name", file.name)
        root.put("size", file.size)
        root.put("hash", file.hash)

        val chunks = JSONArray()
        file.chunks.sortedBy { it.index }.forEach { c ->
            val o = JSONObject()
            o.put("index", c.index)
            o.put("message_id", c.messageId)
            o.put("file_id", c.fileId)
            o.put("size", c.size)
            o.put("offset", c.offset)
            o.put("hash", c.cipherHash)
            o.put("original_hash", c.plainHash)
            if (c.channelId != 0L) o.put("channel_id", c.channelId)
            chunks.put(o)
        }
        root.put("chunks", chunks)
        root.put("encrypted", file.encrypted)
        root.put("compressed", file.compressed)
        root.put("created_at", file.createdAt / 1000.0)
        root.put("modified_at", file.modifiedAt / 1000.0)
        root.put("updated_at", file.modifiedAt / 1000.0)
        root.put("message_id", metadataMessageId)
        file.mimeType?.let { root.put("mime_type", it) }
        root.put("total_chunks", file.chunks.size)
        return root.toString()
    }

    /** A parsed metadata message (chunks included when present). */
    data class ParsedFile(
        val file: VaultFile,
        val metadataMessageId: Long
    )

    fun decodeFile(raw: String): ParsedFile? {
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val id = root.optString("id").ifBlank { return null }
        val name = root.optString("name").ifBlank { return null }
        if (!root.has("hash")) return null
        val hash = root.optString("hash")
        if (hash.isBlank()) return null
        val size = root.optLong("size", 0L)
        val createdAt = (root.optDouble("created_at", 0.0) * 1000.0).toLong()
        val modifiedAt = (root.optDouble("modified_at", createdAt / 1000.0) * 1000.0).toLong()
        val metaId = root.optLong("message_id", 0L)
        val encrypted = root.optBoolean("encrypted", true)
        val compressed = root.optBoolean("compressed", false)
        val mime = root.optString("mime_type").takeIf { it.isNotBlank() }

        val chunks = ArrayList<ChunkRef>()
        root.optJSONArray("chunks")?.let { arr ->
            for (i in 0 until arr.length()) {
                val c = arr.optJSONObject(i) ?: continue
                chunks += ChunkRef(
                    index = c.optInt("index", i),
                    messageId = c.optLong("message_id", 0L),
                    fileId = c.optInt("file_id", 0),
                    size = c.optLong("size", 0L),
                    offset = c.optLong("offset", 0L),
                    cipherHash = c.optString("hash"),
                    plainHash = c.optString("original_hash"),
                    channelId = c.optLong("channel_id", 0L),
                    uploaded = true
                )
            }
        }

        val file = VaultFile(
            id = id,
            name = name,
            size = size,
            hash = hash,
            mimeType = mime,
            kind = com.itamadersomajinc.mycloud.core.model.FileKind.fromMime(mime, name),
            chunks = chunks.sortedBy { it.index },
            encrypted = encrypted,
            compressed = compressed,
            createdAt = if (createdAt > 0) createdAt else System.currentTimeMillis(),
            modifiedAt = if (modifiedAt > 0) modifiedAt else System.currentTimeMillis(),
            metadataMessageId = metaId,
            totalChunks = root.optInt("total_chunks", chunks.size),
        )
        return ParsedFile(file, metaId)
    }

    /** Detects whether a chat message is a TeleVault metadata message. */
    fun looksLikeMetadata(raw: String?): Boolean {
        if (raw == null || raw.length < 40 || !raw.trimStart().startsWith("{")) return false
        return raw.contains("\"hash\"") && raw.contains("\"chunks\"") && raw.contains("\"name\"")
    }

    // ── VaultIndex (pinned) ──────────────────────────────────────────────────

    data class Index(val version: Long, val files: Map<String, Long>, val ownerUserId: Long = 0L)

    fun encodeIndex(index: Index): String {
        val root = JSONObject()
        root.put(INDEX_VERSION_FIELD, index.version)
        if (index.ownerUserId > 0L) root.put("owner_user_id", index.ownerUserId)
        val files = JSONObject()
        index.files.forEach { (id, msg) -> files.put(id, msg) }
        root.put("files", files)
        root.put("updated_at", System.currentTimeMillis() / 1000.0)
        return root.toString()
    }

    fun decodeIndex(raw: String): Index? {
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val filesObj = root.optJSONObject("files") ?: return null
        val map = LinkedHashMap<String, Long>()
        filesObj.keys().forEach { key ->
            map[key] = filesObj.optLong(key, 0L)
        }
        return Index(root.optLong(INDEX_VERSION_FIELD, 0L), map, root.optLong("owner_user_id", 0L))
    }
}

/** Deterministic chunk planner (matches the desktop 20 MB / 32 MB semantics). */
object ChunkPlan {

    data class Slice(val index: Int, val offset: Long, val length: Long)

    fun slices(fileSize: Long, chunkSize: Int): List<Slice> {
        require(fileSize >= 0) { "fileSize must be >= 0" }
        require(chunkSize > 0) { "chunkSize must be > 0" }
        if (fileSize == 0L) return listOf(Slice(0, 0L, 0L))
        val out = ArrayList<Slice>()
        var offset = 0L
        var index = 0
        val size = chunkSize.toLong()
        while (offset < fileSize) {
            val len = minOf(size, fileSize - offset)
            out += Slice(index, offset, len)
            offset += len
            index++
        }
        return out
    }

    fun count(fileSize: Long, chunkSize: Int): Int = slices(fileSize, chunkSize).size
}
