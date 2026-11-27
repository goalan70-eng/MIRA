package com.aislebyte.mira.ui

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt

private const val SCREENSHOT_MAX_EDGE = 2000

internal suspend fun decodeSettingsScreenshot(resolver: ContentResolver, uri: Uri): Bitmap =
    decodeLocalImage(resolver, uri, SCREENSHOT_MAX_EDGE)

internal suspend fun decodeLocalImage(resolver: ContentResolver, uri: Uri, maxEdge: Int): Bitmap =
    withContext(Dispatchers.IO) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            val (width, height) = info.size.let { it.width to it.height }
            val scale = minOf(1f, maxEdge.toFloat() / maxOf(width, height))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSize(
                (width * scale).roundToInt().coerceAtLeast(1),
                (height * scale).roundToInt().coerceAtLeast(1)
            )
        }
    }

internal suspend fun recognizeSettingsScreenshot(bitmap: Bitmap, alternatives: List<String>): ScreenshotLabelMatch =
    locateScreenshotLabel(readScreenshotLines(bitmap), alternatives)

internal suspend fun readScreenshotLines(bitmap: Bitmap): List<ScreenshotTextLine> {
    val recognizer = TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
    return try {
        val result = suspendCancellableCoroutine<Text> { continuation ->
            recognizer.process(InputImage.fromBitmap(bitmap, 0))
                .addOnSuccessListener { continuation.resume(it) }
                .addOnFailureListener { continuation.resumeWithException(it) }
                .addOnCanceledListener { continuation.cancel() }
        }
        result.textBlocks.flatMapIndexed { blockIndex, block ->
            block.lines.map { line ->
                ScreenshotTextLine(
                    text = line.text,
                    bounds = line.boundingBox?.toScreenshotBounds(),
                    words = line.elements.map { ScreenshotTextWord(it.text, it.boundingBox?.toScreenshotBounds()) },
                    blockIndex = blockIndex,
                )
            }
        }
    } finally {
        recognizer.close()
    }
}

private fun Rect.toScreenshotBounds() = ScreenshotBounds(
    left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat(),
)
