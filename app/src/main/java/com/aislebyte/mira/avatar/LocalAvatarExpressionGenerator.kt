package com.aislebyte.mira.avatar

import androidx.core.graphics.get
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** Uses Android's on-device face detector and a bounded pixel warp. */
internal class LocalAvatarExpressionGenerator : AvatarExpressionGenerator {
    override suspend fun generate(reference: AvatarImage, expression: AvatarExpression): AvatarImage {
        return withContext(Dispatchers.Default) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(reference.png, 0, reference.png.size, bounds)
            require(bounds.outWidth in 32..1536 && bounds.outHeight in 32..1536)
            val source = requireNotNull(BitmapFactory.decodeByteArray(reference.png, 0, reference.png.size))
            try {
                val face = requireNotNull(AvatarFaceCropper.findFace(source)) {
                    "Local expression needs a clearly framed face"
                }
                val adjusted = warpLocalAvatarExpression(source, face, expression)
                try {
                    FileAvatarAssetStore.fromBitmap(adjusted)
                } finally {
                    adjusted.recycle()
                }
            } finally {
                source.recycle()
            }
        }
    }
}

internal fun warpLocalAvatarExpression(
    source: Bitmap,
    face: AvatarFaceCropper.Face,
    expression: AvatarExpression,
): Bitmap {
    val distance = face.eyeDistance
    val width = source.width
    val height = source.height
    require(face.confidence >= .50f && distance >= 12f &&
        face.x - distance * .85f >= 0f && face.x + distance * .85f < width &&
        face.y - distance * .48f >= 0f && face.y + distance * 1.24f < height) {
        "Face features need to fit inside the portrait"
    }

    // The platform detector supplies the midpoint and separation of the eyes.
    val mouth = ExpressionArea(face.x, face.y + distance * .90f, distance * .60f, distance * .34f)
    val leftEye = ExpressionArea(face.x - distance * .50f, face.y, distance * .19f, distance * .12f)
    val rightEye = leftEye.copy(x = face.x + distance * .50f)
    require(listOf(leftEye, rightEye, mouth).all {
        Color.alpha(source[it.x.roundToInt(), it.y.roundToInt()]) == 255
    }) { "Face features need to be visible inside the portrait" }

    val areas = when (expression) {
        // The edge falloff limits the peak lift to under a tenth of the inter-eye distance.
        // Keep it visible after the chat header downsamples the photo, within the same mouth mask.
        AvatarExpression.SMILE -> listOf(mouth.copy(widthStretch = .13f, cornerLift = .60f))
        AvatarExpression.HORROR_NEUTRAL -> listOf(
            leftEye.copy(shade = .52f),
            rightEye.copy(shade = .52f),
            mouth.copy(heightStretch = -.20f, cornerLift = -.10f),
        )
    }
    val original = IntArray(width * height).also { source.getPixels(it, 0, width, 0, 0, width, height) }
    val output = original.copyOf()
    for (area in areas) {
        val left = floor(area.x - area.radiusX).toInt().coerceAtLeast(0)
        val top = floor(area.y - area.radiusY).toInt().coerceAtLeast(0)
        val right = ceil(area.x + area.radiusX).toInt().coerceAtMost(width - 1)
        val bottom = ceil(area.y + area.radiusY).toInt().coerceAtMost(height - 1)
        for (y in top..bottom) {
            val localY = (y - area.y) / area.radiusY
            for (x in left..right) {
                val localX = (x - area.x) / area.radiusX
                val falloff = 1f - localX * localX - localY * localY
                val index = y * width + x
                if (falloff <= 0f || Color.alpha(original[index]) != 255) continue

                if (area.shade > 0f) {
                    // Keep the eyelids and gaze in place. Soften reflections at the detected eye centers.
                    val light = 1f - area.shade * falloff * falloff
                    val pixel = original[index]
                    output[index] = Color.rgb(
                        (Color.red(pixel) * light).roundToInt(),
                        (Color.green(pixel) * light).roundToInt(),
                        (Color.blue(pixel) * light).roundToInt(),
                    )
                    continue
                }
                val influence = falloff * falloff * distance
                val sampleX = x - area.widthStretch * localX * influence
                val sampleY = y + (-area.heightStretch * localY + area.cornerLift * localX * localX) * influence
                sampleOpaquePixel(original, width, height, sampleX, sampleY)?.let { output[index] = it }
            }
        }
    }
    return Bitmap.createBitmap(output, width, height, Bitmap.Config.ARGB_8888)
}

private data class ExpressionArea(
    val x: Float,
    val y: Float,
    val radiusX: Float,
    val radiusY: Float,
    val widthStretch: Float = 0f,
    val heightStretch: Float = 0f,
    val cornerLift: Float = 0f,
    val shade: Float = 0f,
)

private fun sampleOpaquePixel(pixels: IntArray, width: Int, height: Int, x: Float, y: Float): Int? {
    val left = floor(x).toInt()
    val top = floor(y).toInt()
    if (left !in 0 until width - 1 || top !in 0 until height - 1) return null

    val topLeft = pixels[top * width + left]
    val topRight = pixels[top * width + left + 1]
    val bottomLeft = pixels[(top + 1) * width + left]
    val bottomRight = pixels[(top + 1) * width + left + 1]
    if (Color.alpha(topLeft and topRight and bottomLeft and bottomRight) != 255) return null

    val dx = x - left
    val dy = y - top
    fun channel(shift: Int): Int {
        val a = topLeft ushr shift and 0xff
        val b = topRight ushr shift and 0xff
        val c = bottomLeft ushr shift and 0xff
        val d = bottomRight ushr shift and 0xff
        val upper = a + (b - a) * dx
        val lower = c + (d - c) * dx
        return (upper + (lower - upper) * dy).roundToInt()
    }
    return Color.rgb(channel(16), channel(8), channel(0))
}
