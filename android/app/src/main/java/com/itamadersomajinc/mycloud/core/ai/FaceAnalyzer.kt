package com.itamadersomajinc.mycloud.core.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.imageembedder.ImageEmbedder
import kotlin.math.max
import kotlin.math.min

/**
 * Face detection (ML Kit, on-device) + per-face embedding (MediaPipe
 * MobileNetV3-Small embedder, on-device). Nothing leaves the phone.
 */
class FaceAnalyzer(private val context: Context) : AutoCloseable {

    data class DetectedFace(
        val boundingBox: Rect,
        val confidence: Float,
        val embedding: FloatArray?
    )

    private val detector = FaceDetection.getClient(
        FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_NONE)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_NONE)
            .setMinFaceSize(0.08f)
            .build()
    )

    private val embedder: ImageEmbedder? = runCatching {
        val base = BaseOptions.builder()
            .setModelAssetPath("models/mobilenet_v3_small.tflite")
            .build()
        val options = ImageEmbedder.ImageEmbedderOptions.builder()
            .setBaseOptions(base)
            .setRunningMode(RunningMode.IMAGE)
            .setL2Normalize(true)
            .setQuantize(false)
            .build()
        ImageEmbedder.createFromOptions(context, options)
    }.getOrNull()

    private val lock = Any()

    /** Returns detected faces with normalized 1024-d embeddings when available. */
    fun detect(bitmap: Bitmap): List<DetectedFace> {
        val image = InputImage.fromBitmap(bitmap, 0)
        val faces = runCatching { Tasks.await(detector.process(image)) }.getOrNull().orEmpty()
        return faces.map { face ->
            val box = face.boundingBox.clamp(bitmap.width, bitmap.height)
            DetectedFace(box, face.trackingId?.let { 1f } ?: 0.9f, embeddingFor(bitmap, box))
        }
    }

    private fun embeddingFor(bitmap: Bitmap, box: Rect): FloatArray? {
        val embedder = embedder ?: return null
        if (box.width() < 24 || box.height() < 24) return null
        val crop = runCatching { Bitmap.createBitmap(bitmap, box.left, box.top, box.width(), box.height()) }
            .getOrNull() ?: return null
        return try {
            synchronized(lock) {
                val mpImage = BitmapImageBuilder(crop).build()
                val result = embedder.embed(mpImage)
                result.embeddingResult().embeddings().firstOrNull()?.floatEmbedding()
            }
        } catch (t: Throwable) {
            null
        } finally {
            if (crop != bitmap) crop.recycle()
        }
    }

    private fun Rect.clamp(width: Int, height: Int): Rect = Rect(
        max(0, left),
        max(0, top),
        min(width, right),
        min(height, bottom)
    )

    override fun close() {
        runCatching { detector.close() }
        runCatching { embedder?.close() }
    }
}
