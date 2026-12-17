package com.proscanner.app

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object OcrHelper {
    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun extractTextFromBitmaps(bitmaps: List<Bitmap>): String {
        val builder = StringBuilder()
        bitmaps.forEachIndexed { index, bitmap ->
            val pageText = recognizeSingle(bitmap)
            if (bitmaps.size > 1) {
                builder.append("--- Pagina ${index + 1} ---\n")
            }
            builder.append(pageText.ifBlank { "(Nessun testo rilevato)" }).append("\n\n")
        }
        return builder.toString().trim()
    }

    private suspend fun recognizeSingle(bitmap: Bitmap): String =
        suspendCancellableCoroutine { cont ->
            val image = InputImage.fromBitmap(bitmap, 0)
            recognizer.process(image)
                .addOnSuccessListener { visionText ->
                    cont.resume(visionText.text)
                }
                .addOnFailureListener { e ->
                    cont.resumeWithException(e)
                }
        }
}
