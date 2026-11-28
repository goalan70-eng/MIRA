package com.aislebyte.mira.documents

import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.os.IBinder
import android.os.Parcel
import android.os.SharedMemory
import android.system.OsConstants
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.math.roundToInt

internal const val MAX_OCR_PAGES = 8
internal const val DOCUMENT_OCR_PAGE_TRANSACTION = IBinder.FIRST_CALL_TRANSACTION + 1
internal const val DOCUMENT_OCR_PAGE_REQUEST = "com.aislebyte.mira.documents.recognizePage"
private const val MAX_SCAN_EDGE = 1600

/** Runs in the isolated reader. The app process receives bounded pixels, never the PDF parser input. */
internal fun PdfRenderer.Page.ocrVia(receiver: IBinder): String? {
    if (width <= 0 || height <= 0) return null
    // A small page needs at most a 2x render for OCR, even when the pixel budget permits more.
    val scale = (MAX_SCAN_EDGE.toFloat() / maxOf(width, height)).coerceAtMost(2f)
    val rasterWidth = (width * scale).roundToInt().coerceIn(1, MAX_SCAN_EDGE)
    val rasterHeight = (height * scale).roundToInt().coerceIn(1, MAX_SCAN_EDGE)
    val raster = createBitmap(rasterWidth, rasterHeight, Bitmap.Config.ARGB_8888)
    try {
        raster.eraseColor(Color.WHITE)
        val transform = Matrix().apply { setScale(rasterWidth.toFloat() / width, rasterHeight.toFloat() / height) }
        render(raster, null, transform, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        SharedMemory.create("mira-document-page", raster.byteCount).use { memory ->
            val pixels = memory.mapReadWrite()
            try {
                raster.copyPixelsToBuffer(pixels)
            } finally {
                SharedMemory.unmap(pixels)
            }
            if (!memory.setProtect(OsConstants.PROT_READ)) return null
            return requestRecognition(receiver, memory, rasterWidth, rasterHeight)
        }
    } finally {
        raster.eraseColor(Color.TRANSPARENT)
        raster.recycle()
    }
}

private fun requestRecognition(receiver: IBinder, memory: SharedMemory, width: Int, height: Int): String? {
    val request = Parcel.obtain()
    val response = Parcel.obtain()
    return try {
        request.writeInterfaceToken(DOCUMENT_OCR_PAGE_REQUEST)
        request.writeInt(width)
        request.writeInt(height)
        request.writeTypedObject(memory, 0)
        if (!receiver.transact(DOCUMENT_OCR_PAGE_TRANSACTION, request, response, 0) ||
            response.hasFileDescriptors() || response.dataSize() > 2 * MAX_EXTRACTED_CHARS + 32
        ) return null
        response.readString()?.takeIf { response.dataAvail() == 0 }
    } catch (_: Exception) {
        null
    } finally {
        response.recycle()
        request.recycle()
    }
}

private val recognizing = AtomicBoolean()
private val runInline = Executor { it.run() }

/** One local OCR task at a time, including native work still finishing after a caller cancels. */
internal suspend fun recognizeDocumentRaster(memory: SharedMemory, width: Int, height: Int): String? {
    if (width !in 1..MAX_SCAN_EDGE || height !in 1..MAX_SCAN_EDGE ||
        memory.size != width * height * 4 || !recognizing.compareAndSet(false, true)
    ) return null

    val raster = try {
        createBitmap(width, height, Bitmap.Config.ARGB_8888)
    } catch (_: Exception) {
        recognizing.set(false)
        return null
    }
    fun releaseRaster() {
        raster.eraseColor(Color.TRANSPARENT)
        raster.recycle()
        recognizing.set(false)
    }
    val recognizer = try {
        val pixels = memory.mapReadOnly()
        try {
            raster.copyPixelsFromBuffer(pixels)
        } finally {
            SharedMemory.unmap(pixels)
        }
        // The bundled Korean model also recognizes Latin text, without a remote model request.
        TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
    } catch (_: Exception) {
        releaseRaster()
        return null
    }
    fun releaseResources() {
        try {
            recognizer.close()
        } finally {
            releaseRaster()
        }
    }
    return suspendCancellableCoroutine { continuation ->
        if (!continuation.isActive) {
            releaseResources()
            return@suspendCancellableCoroutine
        }
        try {
            recognizer.process(InputImage.fromBitmap(raster, 0)).addOnCompleteListener(runInline) { task ->
                val text = try {
                    if (continuation.isActive && task.isSuccessful) task.result.text.take(MAX_EXTRACTED_CHARS + 1)
                    else null
                } catch (_: Exception) {
                    null
                } finally {
                    releaseResources()
                }
                continuation.resume(text)
            }
        } catch (_: Exception) {
            releaseResources()
            continuation.resume(null)
        }
    }
}
