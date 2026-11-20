package com.aislebyte.mira.ui

import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScreenshotRedactionExportTest {
    @Test
    fun masksAllTouchedPixelsAndLeavesOriginalUnchanged() {
        val original = sample()
        val masked = createRedactedScreenshot(original, listOf(ScreenshotBounds(-0.3f, 1.2f, 2.1f, 3.3f)))
        try {
            assertNotSame(original, masked)
            assertEquals(Color.BLACK, masked.getPixel(0, 1))
            assertEquals(Color.BLACK, masked.getPixel(2, 3))
            assertEquals(Color.RED, masked.getPixel(3, 3))
            assertEquals(Color.RED, masked.getPixel(0, 0))
            assertEquals(Color.RED, original.getPixel(0, 1))
        } finally {
            masked.recycle()
            original.recycle()
        }
    }

    @Test
    fun erasesOpaquePixelsWithThePreviewColorFromTheSurroundingBackground() {
        val background = Color.rgb(248, 225, 214)
        val source = Bitmap.createBitmap(12, 10, Bitmap.Config.ARGB_8888).apply {
            eraseColor(background)
            for (y in 2..6) for (x in 3..7) setPixel(x, y, Color.BLUE)
            setPixel(5, 1, Color.RED)
        }
        val mask = ScreenshotBounds(3.2f, 2.3f, 7.9f, 6.4f)
        val previewColor = screenshotMaskColor(source, mask, ScreenshotCover.BACKGROUND)
        val erased = createRedactedScreenshot(source, listOf(mask), ScreenshotCover.BACKGROUND)
        try {
            assertEquals(background, previewColor)
            for (y in 2..6) for (x in 3..7) assertEquals(previewColor, erased.getPixel(x, y))
            assertEquals(Color.RED, erased.getPixel(5, 1))
            assertEquals(Color.BLUE, source.getPixel(3, 2))
        } finally {
            erased.recycle()
            source.recycle()
        }
    }

    @Test
    fun eraseWithoutOpaqueSurroundingsUsesAnOpaqueFallback() {
        val mask = ScreenshotBounds(1f, 1f, 2f, 2f)
        val source = Bitmap.createBitmap(3, 3, Bitmap.Config.ARGB_8888).apply {
            setPixel(1, 1, Color.GREEN)
        }
        val previewColor = screenshotMaskColor(source, mask, ScreenshotCover.BACKGROUND)
        val erased = createRedactedScreenshot(source, listOf(mask), ScreenshotCover.BACKGROUND)
        try {
            assertEquals(Color.WHITE, previewColor)
            assertEquals(previewColor, erased.getPixel(1, 1))
            assertEquals(Color.TRANSPARENT, erased.getPixel(0, 0))
            assertEquals(Color.GREEN, source.getPixel(1, 1))
        } finally {
            erased.recycle()
            source.recycle()
        }
    }

    @Test
    fun rejectsMissingNonFiniteOrEntirelyOffImageMasks() {
        val source = sample()
        try {
            for (masks in listOf(
                emptyList(),
                listOf(ScreenshotBounds(0f, 0f, Float.POSITIVE_INFINITY, 4f)),
                listOf(ScreenshotBounds(5f, 1f, 6f, 2f)),
                listOf(ScreenshotBounds(2f, 1f, 2f, 4f)),
            )) {
                assertThrows(IllegalArgumentException::class.java) { createRedactedScreenshot(source, masks) }
            }
        } finally {
            source.recycle()
        }
    }

    @Test
    fun sharesOnlyDerivedPngWithFileScopedReadGrant(): Unit = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var chooser: Intent? = null
        val capture = object : ContextWrapper(context) {
            override fun startActivity(intent: Intent) {
                chooser = intent
            }
        }
        val source = sample().apply { setPixel(1, 1, Color.GREEN) }
        try {
            assertTrue(shareRedactedScreenshot(
                capture, source, listOf(ScreenshotBounds(1f, 1f, 3f, 3f)), ScreenshotCover.BACKGROUND,
            ))
            val launched = requireNotNull(chooser)
            assertEquals(Intent.ACTION_CHOOSER, launched.action)
            val sending = requireNotNull(IntentCompat.getParcelableExtra(launched, Intent.EXTRA_INTENT, Intent::class.java))
            assertEquals(Intent.ACTION_SEND, sending.action)
            assertEquals("image/png", sending.type)
            val uri = requireNotNull(IntentCompat.getParcelableExtra(sending, Intent.EXTRA_STREAM, Uri::class.java))
            try {
                assertEquals("content", uri.scheme)
                assertEquals("${context.packageName}.redacted-screenshots", uri.authority)
                assertEquals(1, sending.clipData?.itemCount)
                assertEquals(uri, sending.clipData?.getItemAt(0)?.uri)
                assertTrue(sending.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
                val unintendedGrants = Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
                assertEquals(0, sending.flags and unintendedGrants)
                val provider = requireNotNull(context.packageManager.resolveContentProvider(uri.authority!!, 0))
                assertFalse(provider.exported)
                assertTrue(provider.grantUriPermissions)
                assertEquals("image/png", context.contentResolver.getType(uri))
                val decoded = requireNotNull(context.contentResolver.openInputStream(uri)?.use(BitmapFactory::decodeStream))
                try {
                    assertEquals(Color.RED, decoded.getPixel(1, 1))
                    assertEquals(Color.RED, decoded.getPixel(3, 1))
                    assertEquals(Color.GREEN, source.getPixel(1, 1))
                } finally {
                    decoded.recycle()
                }
                assertThrows(IllegalArgumentException::class.java) {
                    FileProvider.getUriForFile(context, uri.authority!!, File(context.cacheDir, "unrelated.png"))
                }
            } finally {
                context.contentResolver.delete(uri, null, null)
            }
        } finally {
            source.recycle()
        }
    }

    @Test
    fun removesGeneratedFileWhenChooserCannotStart(): Unit = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var generatedUri: Uri? = null
        val capture = object : ContextWrapper(context) {
            override fun startActivity(intent: Intent) {
                val send = requireNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java))
                generatedUri = IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, Uri::class.java)
                throw ActivityNotFoundException()
            }
        }
        val source = sample()
        try {
            assertFalse(shareRedactedScreenshot(capture, source, listOf(ScreenshotBounds(1f, 1f, 3f, 3f))))
            assertNotNull(generatedUri)
            assertThrows(java.io.FileNotFoundException::class.java) {
                context.contentResolver.openInputStream(requireNotNull(generatedUri))?.close()
            }
        } finally {
            source.recycle()
        }
    }

    private fun sample(): Bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply {
        eraseColor(Color.RED)
    }
}
