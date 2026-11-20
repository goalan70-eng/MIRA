package com.aislebyte.mira.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsScreenshotOcrTest {
    @Test
    fun bundledRecognizerFindsBothKoreanAndEnglishWithUsefulBounds() = runBlocking {
        val bitmap = fixture("사용 정보 접근", "Usage access")
        try {
            val korean = withTimeout(20_000) { recognizeSettingsScreenshot(bitmap, listOf("사용 정보 접근")) }
            val english = withTimeout(20_000) { recognizeSettingsScreenshot(bitmap, listOf("Usage access")) }
            assertTrue("Expected Korean match", korean is ScreenshotLabelMatch.Found)
            assertTrue("Expected English match", english is ScreenshotLabelMatch.Found)
            val koreanBounds = (korean as ScreenshotLabelMatch.Found).bounds
            val englishBounds = (english as ScreenshotLabelMatch.Found).bounds
            assertTrue(koreanBounds.left in 55f..90f && koreanBounds.top in 60f..140f)
            assertTrue(englishBounds.left in 55f..90f && englishBounds.top in 290f..370f)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun bundledRecognizerDoesNotMarkARepeatedLabelOrAbsentLabel() = runBlocking {
        val bitmap = fixture("Usage access", "Usage access")
        try {
            val repeated = withTimeout(20_000) { recognizeSettingsScreenshot(bitmap, listOf("Usage access")) }
            val absent = withTimeout(20_000) { recognizeSettingsScreenshot(bitmap, listOf("Notifications")) }
            assertEquals(ScreenshotLabelMatch.Ambiguous, repeated)
            assertEquals(ScreenshotLabelMatch.NoMatch, absent)
        } finally {
            bitmap.recycle()
        }
    }

    private fun fixture(first: String, second: String): Bitmap {
        val bitmap = Bitmap.createBitmap(1050, 520, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 80f
        }
        canvas.drawText(first, 65f, 160f, paint)
        canvas.drawText(second, 65f, 390f, paint)
        return bitmap
    }
}
