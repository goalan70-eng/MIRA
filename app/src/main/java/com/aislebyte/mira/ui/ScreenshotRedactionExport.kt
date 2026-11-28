package com.aislebyte.mira.ui

import androidx.core.graphics.get
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.floor

private const val REDACTED_EXPORT_DIRECTORY = "redacted-screenshots"
private const val REDACTED_EXPORT_TTL_MS = 24L * 60 * 60 * 1_000

class RedactedScreenshotFileProvider : FileProvider()

internal enum class ScreenshotCover { BLACK, BACKGROUND }

internal fun screenshotMaskColor(bitmap: Bitmap, mask: ScreenshotBounds, cover: ScreenshotCover): Int {
    if (cover == ScreenshotCover.BLACK) return Color.BLACK
    val pixels = mask.toPixelRect(bitmap.width, bitmap.height) ?: return Color.WHITE
    return maskColor(bitmap, pixels, cover)
}

private fun ScreenshotBounds.toPixelRect(width: Int, height: Int): Rect? {
    if (!hasArea || !left.isFinite() || !top.isFinite() || !right.isFinite() || !bottom.isFinite()) return null
    // Include all pixels the selected area touches, including fractional edges.
    return Rect(
        floor(left.coerceIn(0f, width.toFloat())).toInt(),
        floor(top.coerceIn(0f, height.toFloat())).toInt(),
        ceil(right.coerceIn(0f, width.toFloat())).toInt(),
        ceil(bottom.coerceIn(0f, height.toFloat())).toInt(),
    ).takeUnless { it.isEmpty }
}

private fun maskColor(bitmap: Bitmap, pixels: Rect, cover: ScreenshotCover): Int {
    if (cover == ScreenshotCover.BLACK) return Color.BLACK
    // Sample at most 64 pixels just outside the rectangle. Opaque samples and channel medians
    // avoid transparent fill and reduce the effect of nearby text or isolated color outliers.
    val neighbors = ArrayList<Int>(64)
    fun sample(x: Int, y: Int) {
        if (x !in 0 until bitmap.width || y !in 0 until bitmap.height) return
        val color = bitmap[x, y]
        if (Color.alpha(color) == 255) neighbors.add(color)
    }

    for (step in 1..8) {
        val x = pixels.left + (pixels.width() - 1) * step / 9
        val y = pixels.top + (pixels.height() - 1) * step / 9
        sample(x, pixels.top - 1)
        sample(x, pixels.top - 3)
        sample(x, pixels.bottom)
        sample(x, pixels.bottom + 2)
        sample(pixels.left - 1, y)
        sample(pixels.left - 3, y)
        sample(pixels.right, y)
        sample(pixels.right + 2, y)
    }

    if (neighbors.isEmpty()) return Color.WHITE
    val middle = neighbors.size / 2
    return Color.rgb(
        neighbors.map { Color.red(it) }.sorted()[middle],
        neighbors.map { Color.green(it) }.sorted()[middle],
        neighbors.map { Color.blue(it) }.sorted()[middle],
    )
}

internal fun createRedactedScreenshot(
    bitmap: Bitmap,
    masks: List<ScreenshotBounds>,
    cover: ScreenshotCover = ScreenshotCover.BLACK,
): Bitmap {
    require(masks.isNotEmpty()) { "At least one mask is required" }
    val width = bitmap.width
    val height = bitmap.height
    val pixelMasks = masks.map { mask ->
        requireNotNull(mask.toPixelRect(width, height)) { "Invalid mask bounds" }
    }
    val output = createBitmap(width, height, Bitmap.Config.ARGB_8888)
    try {
        val canvas = Canvas(output)
        // Draw into a new pixel buffer instead of editing or re-encoding the original file.
        canvas.drawBitmap(bitmap, null, Rect(0, 0, width, height), null)
        val solid = Paint().apply { isAntiAlias = false }
        pixelMasks.forEach { pixels ->
            solid.color = maskColor(bitmap, pixels, cover)
            canvas.drawRect(pixels, solid)
        }
        return output
    } catch (e: Exception) {
        output.recycle()
        throw e
    }
}

internal suspend fun shareRedactedScreenshot(
    context: Context,
    bitmap: Bitmap,
    masks: List<ScreenshotBounds>,
    cover: ScreenshotCover = ScreenshotCover.BLACK,
): Boolean {
    var temporaryFile: File? = null
    var chooserStarted = false
    return try {
        val send = withContext(Dispatchers.IO) {
            val redacted = createRedactedScreenshot(bitmap, masks, cover)
            try {
                val directory = File(context.cacheDir, REDACTED_EXPORT_DIRECTORY)
                if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) {
                    throw IOException("Could not create export directory")
                }
                val cutoff = System.currentTimeMillis() - REDACTED_EXPORT_TTL_MS
                directory.listFiles()?.forEach { file ->
                    if (file.isFile && file.name.startsWith("redacted-") &&
                        file.extension == "png" && file.lastModified() < cutoff) {
                        file.delete()
                    }
                }
                val file = File.createTempFile("redacted-", ".png", directory)
                temporaryFile = file
                file.outputStream().use { stream ->
                    if (!redacted.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                        throw IOException("Could not encode redacted image")
                    }
                }
                val uri = FileProvider.getUriForFile(
                    context, "${context.packageName}.redacted-screenshots", file,
                )
                Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = ClipData.newRawUri("Redacted screenshot", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            } finally {
                redacted.recycle()
            }
        }
        withContext(Dispatchers.Main.immediate) {
            context.startActivity(Intent.createChooser(send, null))
            chooserStarted = true
            true
        }
    } catch (e: Exception) {
        when (e) {
            is CancellationException -> throw e
            is IOException, is ActivityNotFoundException, is SecurityException,
            is IllegalArgumentException, is IllegalStateException -> false
            else -> throw e
        }
    } finally {
        if (!chooserStarted) {
            temporaryFile?.let { file ->
                withContext(NonCancellable + Dispatchers.IO) { file.delete() }
            }
        }
    }
}
