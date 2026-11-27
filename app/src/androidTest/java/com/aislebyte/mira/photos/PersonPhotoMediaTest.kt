package com.aislebyte.mira.photos

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class PersonPhotoMediaTest {
    @Test
    fun translatesOnlySelectedLocalImageAndKeepsReadOnlySource() = runBlocking<Unit> {
        withFixtureImage { context, image ->
            val readOnly = Uri.parse("content://other.example/document/preview")
            val outsider = Uri.parse("https://example.com/image.png")
            val filesUri = MediaStore.Files.getContentUri(
                MediaStore.VOLUME_EXTERNAL_PRIMARY, ContentUris.parseId(image),
            )
            val resolved = resolvePersonPhotoMedia(context, listOf(image, image, readOnly, outsider, filesUri))
            assertEquals(
                listOf(PersonPhotoMedia(image, image), PersonPhotoMedia(readOnly, null), PersonPhotoMedia(filesUri, image)),
                resolved,
            )
        }
    }

    @Test
    fun createsSystemConfirmationWithoutChangingImage() = runBlocking<Unit> {
        withFixtureImage { context, image ->
            val reviewed = resolvePersonPhotoMedia(context, listOf(image))
            val pending = createPersonPhotoTrashRequest(context, reviewed, setOf(image))

            assertNotNull(pending)
            val resolver = context.contentResolver
            resolver.query(image, arrayOf(MediaStore.MediaColumns.IS_TRASHED), null, null, null)?.use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            } ?: error("Fixture disappeared before confirmation")
        }
    }

    @Test
    fun changedGalleryRowIsRejectedBeforeAndAfterApproval() = runBlocking<Unit> {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.uiAutomation.grantRuntimePermission(instrumentation.targetContext.packageName, personPhotoGalleryPermissions().first())
        withFixtureImage { context, image ->
            val selected = setOf(image)
            val reviewed = listPersonPhotoGallery(context, null).filter { it.source == image }
            assertEquals(1, reviewed.size)
            assertNotNull(createPersonPhotoGalleryTrashRequest(context, reviewed, selected))
            val values = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, "edited-" + UUID.randomUUID() + ".png") }
            assertEquals(1, context.contentResolver.update(image, values, null, null))
            assertNull(createPersonPhotoGalleryTrashRequest(context, reviewed, selected))
            assertTrue(!trashApprovedPersonPhotos(context, reviewed, selected))
            val current = listPersonPhotoGallery(context, null).filter { it.source == image }
            assertEquals(1, current.size)
            assertTrue(trashApprovedPersonPhotos(context, current, selected))
        }
    }

    @Test
    fun rejectsEmptyOutsideDuplicateAndUnsupportedSelections() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val source = Uri.parse("content://other.example/document/preview")
        val unknown = Uri.parse("content://other.example/document/untouched")
        val image = Uri.parse("content://media/external_primary/images/media/42")
        val otherImage = Uri.parse("content://media/external_primary/images/media/43")
        val reviewed = listOf(PersonPhotoMedia(source, image))

        assertNull(createPersonPhotoTrashRequest(context, reviewed, emptySet()))
        assertNull(createPersonPhotoTrashRequest(context, reviewed, setOf(source, unknown)))
        assertNull(createPersonPhotoTrashRequest(context, reviewed + PersonPhotoMedia(source, otherImage), setOf(source)))
        assertNull(createPersonPhotoTrashRequest(context, listOf(PersonPhotoMedia(source, null)), setOf(source)))

        val invalid = listOf(
            "content://media/external_primary/images/media",
            "content://media/external_primary/images/media/-1",
            "content://media/external_primary/images/media/42?flag=1",
            "content://media/external_primary/video/media/42",
            "content://media/external_primary/file/42",
            "content://another.provider/external_primary/images/media/42",
        )
        invalid.forEach { value ->
            assertNull(createPersonPhotoTrashRequest(context, listOf(PersonPhotoMedia(source, Uri.parse(value))), setOf(source)))
        }
    }

    private suspend fun withFixtureImage(block: suspend (Context, Uri) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val resolver = context.contentResolver
        val image = checkNotNull(resolver.insert(
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "mira-photo-test-" + UUID.randomUUID() + ".png")
                put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/MiraTests")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            },
        ))
        try {
            val bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
            try {
                checkNotNull(resolver.openOutputStream(image, "w")).use {
                    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
            } finally {
                bitmap.recycle()
            }
            val values = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            check(resolver.update(image, values, null, null) == 1)
            block(context, image)
        } finally {
            // Clean up only the fixture this test inserted and owns.
            resolver.delete(image, null, null)
        }
    }
}

