package com.aislebyte.mira.avatar

import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.roundToInt

/** The selected portrait supplies every pixel outside the expression regions. */
internal object AvatarExpressionComposer {
    fun compose(reference: Bitmap, edited: Bitmap): AvatarImage {
        val size = reference.width
        require(reference.height == size)
        val detected = AvatarFaceCropper.findFace(reference)
        val face = detected ?: AvatarFaceCropper.Face(size * .5f, size * .39f, size * .24f)
        val bounds = AvatarCrop().bounds(edited.width, edited.height)
        val target = RectF(0f, 0f, size.toFloat(), size.toFloat())
        if (detected != null) {
            AvatarFaceCropper.findFace(edited)?.let { editFace ->
                val pixelScale = size.toFloat() / bounds.width()
                val x = (editFace.x - bounds.left) * pixelScale
                val y = (editFace.y - bounds.top) * pixelScale
                val scale = face.eyeDistance / (editFace.eyeDistance * pixelScale)
                require(scale in .8f..1.25f && abs(face.x - x) <= size * .12f && abs(face.y - y) <= size * .12f) {
                    "Expression geometry differs from the selected portrait"
                }
                target.set(0f, 0f, size * scale, size * scale)
                target.offset(face.x - x * scale, face.y - y * scale)
            }
        }
        val aligned = createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val editedPixels = try {
            Canvas(aligned).drawBitmap(edited, bounds, target, Paint(Paint.FILTER_BITMAP_FLAG))
            pixelsOf(aligned)
        } finally {
            aligned.recycle()
        }
        val pixels = pixelsOf(reference)
        requireCompatible(pixels, editedPixels, size, face)

        val gap = face.eyeDistance
        val leftEye = Area(face.x - gap * .5f, face.y - gap * .08f, gap * .36f, gap * .32f)
        val rightEye = leftEye.copy(x = face.x + gap * .5f)
        val mouth = Area(face.x, face.y + gap * .89f, gap * .54f, gap * .36f)
        for (y in 0 until size) {
            for (x in 0 until size) {
                val index = y * size + x
                val baseColor = pixels[index]
                val alpha = Color.alpha(baseColor)
                if (alpha == 0) continue
                val editedColor = editedPixels[index]
                val weight = maxOf(leftEye.weight(x, y), rightEye.weight(x, y), mouth.weight(x, y)) *
                    (Color.alpha(editedColor) / 255f)
                if (weight <= 0f) continue
                pixels[index] = Color.argb(
                    alpha,
                    mix(Color.red(baseColor), Color.red(editedColor), weight),
                    mix(Color.green(baseColor), Color.green(editedColor), weight),
                    mix(Color.blue(baseColor), Color.blue(editedColor), weight),
                )
            }
        }
        val output = Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
        return try { FileAvatarAssetStore.fromBitmap(output) } finally { output.recycle() }
    }

    private fun pixelsOf(bitmap: Bitmap): IntArray =
        IntArray(bitmap.width * bitmap.height).also {
            bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        }

    // Compare the nose and immediate surroundings, which should not change across expressions.
    private fun requireCompatible(reference: IntArray, edited: IntArray, size: Int, face: AvatarFaceCropper.Face) {
        var difference = 0
        var samples = 0
        for (row in 0..3) {
            val y = (face.y + face.eyeDistance * (.28f + row * .08f)).roundToInt()
            if (y !in 0 until size) continue
            for (column in -4..4) {
                val x = (face.x + face.eyeDistance * column * .11f).roundToInt()
                if (x !in 0 until size) continue
                val index = y * size + x
                val baseColor = reference[index]
                if (Color.alpha(baseColor) < 128) continue
                val editColor = edited[index]
                require(Color.alpha(editColor) >= 128) { "Expression image is missing face pixels" }
                difference += abs(Color.red(baseColor) - Color.red(editColor)) +
                    abs(Color.green(baseColor) - Color.green(editColor)) + abs(Color.blue(baseColor) - Color.blue(editColor))
                samples++
            }
        }
        require(samples > 0 && difference <= samples * 3 * 38) {
            "Expression colors differ from the selected portrait"
        }
    }

    private fun mix(base: Int, edited: Int, weight: Float): Int = (base + (edited - base) * weight).roundToInt()

    private data class Area(val x: Float, val y: Float, val radiusX: Float, val radiusY: Float) {
        fun weight(pixelX: Int, pixelY: Int): Float {
            val dx = (pixelX + .5f - x) / radiusX
            val dy = (pixelY + .5f - y) / radiusY
            return ((1f - dx * dx - dy * dy) / .45f).coerceIn(0f, 1f)
        }
    }
}
