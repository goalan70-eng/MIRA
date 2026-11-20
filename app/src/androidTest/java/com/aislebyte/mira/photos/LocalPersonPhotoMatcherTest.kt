package com.aislebyte.mira.photos

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocalPersonPhotoMatcherTest {
    @Test fun bundledModelsFindATransformedFaceAndRejectDifferentPhoto(): Unit = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext
        val uris = mutableListOf<Uri>()
        val original = instrumentation.context.assets.open("person_photo_fixtures/nasa-eileen-collins.png")
            .use { checkNotNull(BitmapFactory.decodeStream(it)) }
        val other = instrumentation.context.assets.open("person_photo_fixtures/nasa-sally-ride.jpg")
            .use { checkNotNull(BitmapFactory.decodeStream(it)) }
        val transformed = Bitmap.createBitmap(1120, 540, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(transformed)
            canvas.drawColor(Color.DKGRAY)
            val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(original, null, Rect(35, 38, 495, 498), paint)
            canvas.drawBitmap(other, null, Rect(625, 38, 1085, 498), paint)

            val referenceUri = writeImage(app, original).also(uris::add)
            val similarUri = writeImage(app, transformed).also(uris::add)
            val otherUri = writeImage(app, other).also(uris::add)
            assertNotEquals(referenceUri, similarUri)

            val matcher = LocalPersonPhotoMatcher(app)
            val reference = matcher.detect(referenceUri)
            val otherFaces = matcher.detect(otherUri)
            try {
                assertTrue("The local detector should find the reference face", reference.isNotEmpty())
                assertTrue("The unrelated fixture must also contain a detectable face", otherFaces.isNotEmpty())
                val progress = mutableListOf<Int>()
                val result = matcher.search(reference.first(), listOf(otherUri, similarUri, otherUri)) { progress += it }
                assertEquals(listOf(similarUri), result.matches.map { it.uri })
                val highlight = checkNotNull(result.matches.single().highlight)
                assertTrue("The matching face should be highlighted in the left portrait",
                    highlight.left >= 0f && highlight.right < 0.5f && highlight.right > highlight.left)
                assertEquals(0, result.unreadable)
                assertEquals(listOf(1, 2), progress)
            } finally {
                (reference + otherFaces).forEach { it.preview.recycle() }
            }
        } finally {
            for (uri in uris) app.contentResolver.delete(uri, null, null)
            listOf(original, other, transformed).forEach(Bitmap::recycle)
        }
    }

    private fun writeImage(context: Context, bitmap: Bitmap): Uri {
        val resolver = context.contentResolver
        val uri = checkNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "MiraMatcherTest-" + System.nanoTime() + ".png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }))
        try {
            checkNotNull(resolver.openOutputStream(uri)).use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            return uri
        } catch (error: Exception) {
            resolver.delete(uri, null, null)
            throw error
        }
    }
}
