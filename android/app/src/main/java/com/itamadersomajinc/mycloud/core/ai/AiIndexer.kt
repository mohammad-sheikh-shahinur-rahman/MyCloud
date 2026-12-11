package com.itamadersomajinc.mycloud.core.ai

import android.content.Context
import android.graphics.Bitmap
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.itamadersomajinc.mycloud.core.data.db.FaceEntity
import com.itamadersomajinc.mycloud.core.data.db.MediaIndexDao
import com.itamadersomajinc.mycloud.core.data.db.MediaIndexEntity
import com.itamadersomajinc.mycloud.core.data.db.PeopleDao
import com.itamadersomajinc.mycloud.core.data.db.PersonEntity
import com.itamadersomajinc.mycloud.core.data.prefs.SettingsRepository
import com.itamadersomajinc.mycloud.core.model.MediaItem
import com.itamadersomajinc.mycloud.core.util.TvLog
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt
import kotlinx.coroutines.flow.first

/**
 * Builds the on-device media index: labels, OCR text, dHash and face
 * embeddings. Runs fully offline and is idempotent per media id.
 */
class AiIndexer(
    private val context: Context,
    private val mediaIndexDao: MediaIndexDao,
    private val peopleDao: PeopleDao,
    private val settings: SettingsRepository
) : AutoCloseable {

    private val tag = "AiIndexer"
    private val faces = FaceAnalyzer(context)
    private val ocr = OcrEngine(context)
    private val labeler by lazy {
        ImageLabeling.getClient(ImageLabelerOptions.Builder().setConfidenceThreshold(0.6f).build())
    }

    suspend fun index(item: MediaItem, force: Boolean = false): MediaIndexEntity? {
        val prefs = settings.current()
        if (!prefs.aiIndexing) return null
        val existing = mediaIndexDao.get(item.id)
        if (existing != null && !force) return existing

        val bitmap = runCatching { ImageDecoder.decode(context, item.uri) }.getOrNull() ?: return null
        try {
            var labels = emptyList<String>()
            if (prefs.labelCategories && !item.isVideo) {
                labels = runCatching {
                    Tasks.await(labeler.process(InputImage.fromBitmap(bitmap, 0)))
                        .map { it.text }.distinct().take(12)
                }.getOrDefault(emptyList())
            }

            var text = ""
            if (prefs.ocrEnabled && !item.isVideo) {
                text = runCatching { ocr.recognize(bitmap, prefs.banglaOcrEnabled) }.getOrDefault("")
            }

            val dhash = if (!item.isVideo) runCatching { DHash.compute(bitmap) }.getOrDefault(0L) else 0L

            var faceList = emptyList<FaceAnalyzer.DetectedFace>()
            if (prefs.faceClustering && !item.isVideo) {
                faceList = runCatching { faces.detect(bitmap) }.getOrDefault(emptyList())
            }

            val entity = MediaIndexEntity(
                mediaId = item.id,
                ocrText = text,
                labels = labels.joinToString(","),
                perceptualHash = dhash,
                faceCount = faceList.size,
                scannedAt = System.currentTimeMillis(),
                embedding = null
            )
            mediaIndexDao.upsert(entity)

            if (faceList.isNotEmpty()) {
                val rows = faceList.mapNotNull { face ->
                    val emb = face.embedding ?: return@mapNotNull null
                    FaceEntity(
                        personId = null,
                        mediaId = item.id,
                        embedding = emb.toBytes(),
                        confidence = face.confidence,
                        createdAt = System.currentTimeMillis()
                    )
                }
                if (rows.isNotEmpty()) {
                    rows.forEach { assignToPerson(it) }
                }
            }
            TvLog.d(tag, "indexed ${item.id}: labels=${labels.size} text=${text.length} faces=${faceList.size}")
            return entity
        } catch (t: Throwable) {
            TvLog.w(tag, "indexing failed for ${item.id}", t)
            return existing
        } finally {
            bitmap.recycle()
        }
    }

    private suspend fun assignToPerson(face: FaceEntity) {
        val target = face.embedding.toFloats()
        val assigned = peopleDao.assignedFaces()
        val faceId = peopleDao.insertFace(face)
        if (assigned.isEmpty()) {
            peopleDao.assignFace(faceId, createPersonFor().id)
            return
        }
        val grouped = assigned.groupBy { it.personId }
        var bestPerson = 0L
        var bestScore = 0.0
        grouped.forEach { (personId, list) ->
            if (personId == null) return@forEach
            val centroid = centroid(list.map { it.embedding.toFloats() }) ?: return@forEach
            val score = cosine(target, centroid)
            if (score > bestScore) {
                bestScore = score
                bestPerson = personId
            }
        }
        val threshold = 0.78
        if (bestPerson != 0L && bestScore >= threshold) {
            peopleDao.assignFace(faceId, bestPerson)
        } else {
            peopleDao.assignFace(faceId, createPersonFor().id)
        }
    }

    private suspend fun createPersonFor(): PersonEntity {
        val count = runCatching { peopleDao.observePeople().first().size }.getOrDefault(0)
        val person = PersonEntity(name = "Person ${count + 1}", createdAt = System.currentTimeMillis())
        val id = peopleDao.insertPerson(person)
        return person.copy(id = id)
    }

    private fun centroid(vectors: List<FloatArray>): FloatArray? {
        if (vectors.isEmpty()) return null
        val dim = vectors.first().size
        val out = FloatArray(dim)
        vectors.forEach { v -> for (i in 0 until minOf(dim, v.size)) out[i] += v[i] }
        val norm = sqrt(out.sumOf { (it * it).toDouble() }).toFloat()
        if (norm > 0f) for (i in out.indices) out[i] /= norm
        return out
    }

    private fun cosine(a: FloatArray, b: FloatArray): Double {
        val n = minOf(a.size, b.size)
        var dot = 0.0
        var na = 0.0
        var nb = 0.0
        for (i in 0 until n) {
            dot += a[i] * b[i]
            na += a[i] * a[i]
            nb += b[i] * b[i]
        }
        if (na == 0.0 || nb == 0.0) return 0.0
        return dot / (sqrt(na) * sqrt(nb))
    }

    override fun close() {
        runCatching { faces.close() }
        runCatching { ocr.close() }
        runCatching { labeler.close() }
    }
}

fun FloatArray.toBytes(): ByteArray {
    val buffer = ByteBuffer.allocate(size * 4).order(ByteOrder.LITTLE_ENDIAN)
    forEach { buffer.putFloat(it) }
    return buffer.array()
}

fun ByteArray.toFloats(): FloatArray {
    if (isEmpty()) return FloatArray(0)
    val buffer = ByteBuffer.wrap(this).order(ByteOrder.LITTLE_ENDIAN)
    val out = FloatArray(size / 4)
    for (i in out.indices) out[i] = buffer.float
    return out
}
