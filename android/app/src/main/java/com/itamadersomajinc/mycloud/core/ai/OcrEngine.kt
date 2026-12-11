package com.itamadersomajinc.mycloud.core.ai

import android.content.Context
import android.graphics.Bitmap
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.googlecode.tesseract.android.TessBaseAPI
import com.itamadersomajinc.mycloud.core.util.TvLog
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * On-device OCR.
 *
 * - Latin + Devanagari scripts: ML Kit (bundled models, fast).
 * - Bangla script: Tesseract (`ben.traineddata` shipped in assets), because
 *   ML Kit has no Bengali recognizer.
 *
 * Nothing is uploaded; if a model is unavailable the engine degrades to the
 * other one instead of fabricating text.
 */
class OcrEngine(private val context: Context) : AutoCloseable {

    private val tag = "OcrEngine"
    private val latin: TextRecognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private val devanagari: TextRecognizer by lazy {
        TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
    }

    private val tesseract = TessBaseAPI()
    private val tesseractReady = AtomicBoolean(false)
    private val tesseractLock = Any()

    private fun ensureTesseract(language: String = "ben"): Boolean {
        if (tesseractReady.get()) return true
        return synchronized(tesseractLock) {
            if (tesseractReady.get()) return@synchronized true
            val dataDir = File(context.filesDir, "tessdata").apply { mkdirs() }
            for (name in listOf("ben.traineddata", "eng.traineddata")) {
                val target = File(dataDir, name)
                if (!target.exists() || target.length() == 0L) {
                    runCatching {
                        context.assets.open(name).use { input ->
                            target.outputStream().use { output -> input.copyTo(output) }
                        }
                    }.onFailure { TvLog.w(tag, "cannot stage $name", it) }
                }
            }
            // tess-two expects the parent directory that contains `tessdata/`.
            val ok = runCatching { tesseract.init(context.filesDir.absolutePath + "/", language) }
                .onFailure { TvLog.w(tag, "tesseract init failed", it) }
                .getOrDefault(false)
            tesseractReady.set(ok)
            ok
        }
    }

    /** Runs every available recognizer and concatenates the unique lines. */
    suspend fun recognize(bitmap: Bitmap, banglaEnabled: Boolean): String {
        val lines = LinkedHashSet<String>()

        runCatching { Tasks.await(latin.process(InputImage.fromBitmap(bitmap, 0))) }
            .getOrNull()?.let { result -> result.textBlocks.forEach { b -> b.lines.forEach { lines += it.text } } }

        runCatching { Tasks.await(devanagari.process(InputImage.fromBitmap(bitmap, 0))) }
            .getOrNull()?.let { result -> result.textBlocks.forEach { b -> b.lines.forEach { lines += it.text } } }

        if (banglaEnabled) {
            synchronized(tesseractLock) {
                if (ensureTesseract("ben")) {
                    runCatching {
                        tesseract.setImage(bitmap)
                        tesseract.getUTF8Text()?.lineSequence()?.forEach { if (it.isNotBlank()) lines += it.trim() }
                    }.onFailure { TvLog.w(tag, "tesseract OCR failed", it) }
                }
            }
        }
        return lines.joinToString("\n").trim()
    }

    /** Language hints derived from the recognized characters (UI badges). */
    fun detectScripts(text: String): List<String> {
        val out = ArrayList<String>(3)
        if (text.any { it in '\u0980'..'\u09FF' }) out += "bn"
        if (text.any { it in '\u0900'..'\u097F' }) out += "hi"
        if (text.any { it.isLetter() && it.code < 0x0250 }) out += "en"
        return out
    }

    override fun close() {
        runCatching { latin.close() }
        runCatching { devanagari.close() }
        runCatching { if (tesseractReady.get()) tesseract.end() }
    }
}
