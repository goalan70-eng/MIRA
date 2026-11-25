package com.aislebyte.mira.avatar

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalAvatarExpressionGeneratorTest {
    @Test fun facelessInputCannotProduceAnExpression() = runBlocking {
        val image = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        val reference = try {
            image.eraseColor(Color.BLUE)
            FileAvatarAssetStore.fromBitmap(image)
        } finally {
            image.recycle()
        }
        val generator = LocalAvatarExpressionGenerator()
        for (expression in AvatarExpression.entries) {
            val failure = runCatching { generator.generate(reference, expression) }
            assertTrue(failure.exceptionOrNull() is IllegalArgumentException)
        }
    }

    @Test fun smileOnlyChangesOpaquePixelsAroundTheDetectedMouth() {
        val reference = testPortrait()
        try {
            val face = AvatarFaceCropper.Face(80f, 57f, 36f, .8f)
            val generated = warpLocalAvatarExpression(reference, face, AvatarExpression.SMILE)
            try {
                var modifiedPixels = 0
                for (y in 0 until reference.height) {
                    for (x in 0 until reference.width) {
                        val before = reference.getPixel(x, y)
                        val after = generated.getPixel(x, y)
                        assertEquals(Color.alpha(before), Color.alpha(after))
                        if (before == after) continue
                        assertTrue(x in 57..103 && y in 76..103)
                        modifiedPixels++
                    }
                }
                assertTrue(modifiedPixels > 60)
            } finally {
                generated.recycle()
            }
        } finally {
            reference.recycle()
        }
    }

    @Test fun horrorKeepsTheRestOfThePortraitIntact() {
        val reference = testPortrait()
        try {
            val face = AvatarFaceCropper.Face(80f, 57f, 36f, .8f)
            val generated = warpLocalAvatarExpression(reference, face, AvatarExpression.HORROR_NEUTRAL)
            try {
                var modifiedPixels = 0
                for (y in 0 until reference.height) {
                    for (x in 0 until reference.width) {
                        val before = reference.getPixel(x, y)
                        val after = generated.getPixel(x, y)
                        assertEquals(Color.alpha(before), Color.alpha(after))
                        if (before == after) continue
                        val eyeArea = (x in 48..76 || x in 84..113) && y in 39..71
                        val mouthArea = x in 57..103 && y in 76..103
                        assertTrue(eyeArea || mouthArea)
                        modifiedPixels++
                    }
                }
                assertTrue(modifiedPixels > 40)
            } finally {
                generated.recycle()
            }
        } finally {
            reference.recycle()
        }
    }

    @Test fun eerieGazePreservesEyeGeometryAndSoftensBothReflections() {
        val base = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }
        val face = AvatarFaceCropper.Face(80f, 57f, 36f, .8f)
        val eyes = listOf(62, 98)
        for (cx in eyes) {
            for (y in 53..61) for (x in cx - 6..cx + 6) {
                base.setPixel(x, y, if ((x + y) % 2 == 0) Color.RED else Color.BLUE)
            }
            base.setPixel(cx, 57, Color.WHITE)
        }
        try {
            val result = warpLocalAvatarExpression(base, face, AvatarExpression.HORROR_NEUTRAL)
            try {
                for (cx in eyes) {
                    for (y in 47..67) for (x in cx - 12..cx + 12) {
                        val before = base.getPixel(x, y)
                        val after = result.getPixel(x, y)
                        if (before == Color.RED || before == Color.BLUE) {
                            // Alternating one-pixel stripes detect even subpixel spatial interpolation.
                            assertEquals(0, Color.green(after))
                            if (before == Color.RED) {
                                assertEquals(0, Color.blue(after))
                                assertTrue(Color.red(after) > 0)
                            } else {
                                assertEquals(0, Color.red(after))
                                assertTrue(Color.blue(after) > 0)
                            }
                        }
                        if (y !in 53..61 || x !in cx - 6..cx + 6) assertEquals(before, after)
                    }
                    val highlight = result.getPixel(cx, 57)
                    assertTrue(Color.red(highlight) in 100..200)
                    assertEquals(Color.red(highlight), Color.blue(highlight))
                }
            } finally { result.recycle() }
        } finally { base.recycle() }
    }

    @Test fun nasaPhotoProducesLocalExpressionsAndKeepsOriginalPortrait() = runBlocking {
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        val source = assets.open("person_photo_fixtures/nasa-eileen-collins.png").use { stream ->
            requireNotNull(BitmapFactory.decodeStream(stream))
        }
        val reference = try {
            AvatarFaceCropper.manualPortrait(source, AvatarCrop()).image
        } finally {
            source.recycle()
        }
        val originalBytes = reference.png.copyOf()
        val original = requireNotNull(BitmapFactory.decodeByteArray(originalBytes, 0, originalBytes.size))
        try {
            assertEquals(Color.TRANSPARENT, original.getPixel(0, 0))
            val originalPixels = original.pixels()
            val generator = LocalAvatarExpressionGenerator()
            val variants = AvatarExpression.entries
            for (expression in variants) {
                val result = generator.generate(reference, expression)
                val generated = requireNotNull(BitmapFactory.decodeByteArray(result.png, 0, result.png.size))
                try {
                    assertEquals(original.width, generated.width)
                    assertEquals(original.height, generated.height)
                    val changedPixels = generated.pixels()
                    assertTrue("Alpha changed for " + expression.name, changedPixels.indices.all {
                        Color.alpha(changedPixels[it]) == Color.alpha(originalPixels[it])
                    })
                    val count = changedPixels.indices.count { changedPixels[it] != originalPixels[it] }
                    assertTrue("Unexpected changed pixel count for " + expression.name + ": " + count,
                        count in 20..(originalPixels.size / 20))
                } finally {
                    generated.recycle()
                }
                assertArrayEquals(originalBytes, reference.png)
            }
        } finally {
            original.recycle()
        }
    }

    private fun Bitmap.pixels(): IntArray = IntArray(width * height).also {
        getPixels(it, 0, width, 0, 0, width, height)
    }

    private fun testPortrait(): Bitmap {
        val size = 160
        val pixels = IntArray(size * size) { index ->
            val x = index % size
            val y = index / size
            val dx = x - size / 2
            val dy = y - size / 2
            if (dx * dx + dy * dy >= 76 * 76) Color.TRANSPARENT
            else Color.rgb(x, y, (x + y).coerceAtMost(255))
        }
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
    }
}
