package com.aislebyte.mira.avatar

import android.content.ContentResolver
import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.media.FaceDetector
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.roundToInt

data class LocalAvatarPreview(val image: AvatarImage, val faceDetected: Boolean)

internal data class AvatarCrop(val x: Float = .5f, val y: Float = .5f, val zoom: Float = 1f) {
    fun bounds(width: Int, height: Int): Rect {
        val limit = minOf(width, height)
        val edge = (limit / zoom).roundToInt().coerceIn(1, limit)
        val left = (x * width - edge / 2f).roundToInt().coerceIn(0, width - edge)
        val top = (y * height - edge / 2f).roundToInt().coerceIn(0, height - edge)
        return Rect(left, top, left + edge, top + edge)
    }

    fun adjusted(width: Int, height: Int, panX: Float, panY: Float, zoom: Float): AvatarCrop {
        val updatedZoom = zoom.coerceIn(1f, 5f)
        val edge = minOf(width, height) / updatedZoom
        val halfWidth = edge / (2 * width)
        val halfHeight = edge / (2 * height)
        return AvatarCrop(
            (x - panX * edge / width).coerceIn(halfWidth, 1f - halfWidth),
            (y - panY * edge / height).coerceIn(halfHeight, 1f - halfHeight),
            updatedZoom,
        )
    }
}

object AvatarFaceCropper {
    private const val OUTPUT = 512

    suspend fun decodePhoto(resolver: ContentResolver, uri: Uri): Bitmap = withContext(Dispatchers.IO) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            val size = info.size
            val scale = minOf(1f, 1024f / maxOf(size.width, size.height))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSize((size.width * scale).roundToInt().coerceAtLeast(1),
                (size.height * scale).roundToInt().coerceAtLeast(1))
        }
    }

    internal fun manualPortrait(bitmap: Bitmap, crop: AvatarCrop): LocalAvatarPreview =
        LocalAvatarPreview(render(bitmap, crop.bounds(bitmap.width, bitmap.height)), faceDetected = false)

    fun portrait(bitmap: Bitmap, detectFace: Boolean = true): LocalAvatarPreview {
        val face = if (detectFace) findFace(bitmap) else null
        return LocalAvatarPreview(render(bitmap, cropBounds(bitmap.width, bitmap.height, face)), face != null)
    }

    internal fun roundReference(bitmap: Bitmap): Bitmap =
        circularCrop(bitmap, AvatarCrop().bounds(bitmap.width, bitmap.height))

    private fun render(bitmap: Bitmap, bounds: Rect): AvatarImage {
        val output = circularCrop(bitmap, bounds)
        return try { FileAvatarAssetStore.fromBitmap(output) } finally { output.recycle() }
    }

    private fun circularCrop(bitmap: Bitmap, bounds: Rect): Bitmap {
        val output = createBitmap(OUTPUT, OUTPUT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawCircle(OUTPUT / 2f, OUTPUT / 2f, OUTPUT / 2f, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(bitmap, bounds, Rect(0, 0, OUTPUT, OUTPUT), paint)
        return output
    }

    internal data class Face(val x: Float, val y: Float, val eyeDistance: Float, val confidence: Float = 1f)

    internal fun chooseFace(width: Int, height: Int, faces: List<Face>): Face? {
        // Generated candidates request a single centered portrait. Prefer a plausible, confident
        // face in that region over a large low-confidence background candidate.
        val ranked = faces.filter { face ->
            face.confidence.isFinite() && face.confidence >= .45f &&
                face.x in (width * .10f)..(width * .90f) &&
                face.y in (height * .08f)..(height * .82f) &&
                face.eyeDistance.isFinite() && face.eyeDistance in 1f..(minOf(width, height) / 2f)
        }.map { face ->
            val distance = hypot(face.x / width - .5f, face.y / height - .4f)
            face to (face.confidence - .22f * distance)
        }.sortedByDescending { it.second }
        val first = ranked.firstOrNull() ?: return null
        val second = ranked.getOrNull(1)
        return if (second != null && first.second - second.second < .015f) null else first.first
    }

    internal fun cropBounds(width: Int, height: Int, face: Face?): Rect {
        val limit = minOf(width, height)
        val edge = (face?.let { (it.eyeDistance * 4.7f).roundToInt() } ?: limit).coerceIn(1, limit)
        val x = face?.x ?: width / 2f
        val y = face?.let { it.y + it.eyeDistance * 0.5f } ?: height / 2f
        val left = (x - edge / 2f).roundToInt().coerceIn(0, width - edge)
        val top = (y - edge / 2f).roundToInt().coerceIn(0, height - edge)
        return Rect(left, top, left + edge, top + edge)
    }

    internal fun findFace(bitmap: Bitmap): Face? {
        val scale = minOf(1f, 640f / maxOf(bitmap.width, bitmap.height))
        val width = ((bitmap.width * scale).toInt() / 2 * 2).coerceAtLeast(2)
        val height = (bitmap.height * scale).toInt().coerceAtLeast(1)
        if (width < 32 || height < 32) return null
        val input = createBitmap(width, height, Bitmap.Config.RGB_565)
        return try {
            Canvas(input).drawBitmap(bitmap, null, Rect(0, 0, width, height), Paint(Paint.FILTER_BITMAP_FLAG))
            val faces = arrayOfNulls<FaceDetector.Face>(5)
            FaceDetector(width, height, faces.size).findFaces(input, faces)
            val candidates = faces.filterNotNull().map { face ->
                val center = PointF()
                face.getMidPoint(center)
                Face(center.x * bitmap.width / width, center.y * bitmap.height / height,
                    face.eyesDistance() * bitmap.width / width, face.confidence())
            }
            chooseFace(bitmap.width, bitmap.height, candidates)
        } catch (_: RuntimeException) {
            null
        } finally {
            input.recycle()
        }
    }
}
