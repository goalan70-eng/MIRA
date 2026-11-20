package com.aislebyte.mira.photos

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class QuizHeifReaderTest {
    @Test fun readsTaggedHeicWithAndWithoutLocationConsent() = runBlocking<Unit> {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val resolver = context.contentResolver
        val locationGranted = context.checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val uri = requireNotNull(resolver.insert(
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "quiz-" + UUID.randomUUID() + ".heic")
                put(MediaStore.MediaColumns.MIME_TYPE, "image/heic")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/MiraTests")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            },
        ))
        try {
            // A 32x32 solid-color image with synthetic EXIF, generated locally with libheif.
            instrumentation.context.assets.open("quiz-tagged.heic").use { input ->
                requireNotNull(resolver.openOutputStream(uri)).use { output -> input.copyTo(output) }
            }
            check(resolver.update(uri, ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }, null, null) == 1)

            val withLocation = requireNotNull(readQuizPhoto(context, uri, true))
            assertEquals(LocalDate.of(2024, 2, 29), withLocation.date)
            if (locationGranted) {
                assertEquals(-33.86667, requireNotNull(withLocation.latitude), 0.0001)
                assertEquals(151.2, requireNotNull(withLocation.longitude), 0.0001)
            } else {
                assertNull(withLocation.latitude)
                assertNull(withLocation.longitude)
            }

            val withoutLocation = requireNotNull(readQuizPhoto(context, uri, false))
            assertEquals(withLocation.date, withoutLocation.date)
            assertNull(withoutLocation.latitude)
            assertNull(withoutLocation.longitude)
        } finally {
            resolver.delete(uri, null, null)
        }
    }
}
