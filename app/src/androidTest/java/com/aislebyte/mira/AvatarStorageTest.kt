package com.aislebyte.mira

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.mira.avatar.*
import kotlinx.coroutines.*
import kotlin.coroutines.CoroutineContext
import java.util.concurrent.ConcurrentLinkedQueue
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class AvatarStorageTest {
    private fun directory() = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "avatar-${UUID.randomUUID()}")
    @Test fun selectedImageSurvivesReopenAndExplicitReset() = runBlocking {
        val directory = directory()
        try {
            val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply { eraseColor(0xff86a5b8.toInt()) }
            val image = FileAvatarAssetStore.fromBitmap(bitmap); bitmap.recycle()
            val store = FileAvatarAssetStore(directory); assertNull(store.load())
            store.save(image)
            assertArrayEquals(image.png, FileAvatarAssetStore(directory).load()!!.png)
            store.clear(); assertNull(FileAvatarAssetStore(directory).load())
        } finally { directory.listFiles()?.forEach { it.delete() }; directory.delete() }
    }
    @Test fun cloudProvenanceIsBoundToTheEncryptedSelectedPortrait() = runBlocking {
        val directory = directory()
        try {
            val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
            val local = try { FileAvatarAssetStore.fromBitmap(bitmap) } finally { bitmap.recycle() }
            val store = FileAvatarAssetStore(directory)
            store.save(local.copy(cloudGenerated = true))
            val reopened = FileAvatarAssetStore(directory)
            assertTrue(reopened.load()!!.cloudGenerated)
            reopened.save(local)
            assertFalse(store.load()!!.cloudGenerated)
        } finally { directory.listFiles()?.forEach { it.delete() }; directory.delete() }
    }

    @Test fun legacyPortraitIsEncryptedWhenReopened() = runBlocking {
        val directory = directory()
        check(directory.mkdirs())
        try {
            val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
            val image = try { FileAvatarAssetStore.fromBitmap(bitmap) } finally { bitmap.recycle() }
            val file = File(directory, "selected-avatar.png").apply { writeBytes(image.png) }
            assertArrayEquals(image.png, FileAvatarAssetStore(directory).load()!!.png)
            val encrypted = file.readBytes()
            assertFalse(encrypted.copyOfRange(0, 8).contentEquals(image.png.copyOfRange(0, 8)))
            assertArrayEquals(image.png, FileAvatarAssetStore(directory).load()!!.png)
            file.writeBytes(encrypted.copyOf().apply { this[lastIndex] = (last().toInt() xor 1).toByte() })
            assertTrue(runCatching { FileAvatarAssetStore(directory).load() }.isFailure)
        } finally { directory.listFiles()?.forEach { it.delete() }; directory.delete() }
    }

    @Test fun invalidImageCannotReplaceAnExistingSelection() = runBlocking {
        val directory = directory()
        try {
            val bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
            val valid = FileAvatarAssetStore.fromBitmap(bitmap); bitmap.recycle()
            val store = FileAvatarAssetStore(directory); store.save(valid)
            assertTrue(runCatching { store.save(AvatarImage(byteArrayOf(1, 2, 3))) }.isFailure)
            assertArrayEquals(valid.png, store.load()!!.png)
            File(directory, "selected-avatar.png").writeBytes(byteArrayOf(1, 2, 3))
            assertTrue(runCatching { store.load() }.isFailure)
            store.clear(); assertNull(store.load())
        } finally { directory.listFiles()?.forEach { it.delete() }; directory.delete() }
    }
    @Test fun generatedBitmapIsBoundedAndCorruptPngIsRejected() {
        val bitmap = Bitmap.createBitmap(1600, 1200, Bitmap.Config.ARGB_8888)
        val image = FileAvatarAssetStore.fromBitmap(bitmap); bitmap.recycle()
        FileAvatarAssetStore.validate(image)
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeByteArray(image.png, 0, image.png.size, bounds)
        assertEquals(768, bounds.outWidth); assertEquals(576, bounds.outHeight)
        assertTrue(runCatching { FileAvatarAssetStore.validate(AvatarImage(image.png.copyOf(12))) }.isFailure)
    }
    @Test fun committedRevisionRemainsVisibleWhenTheCallerIsCancelledBeforeResume()=runBlocking {
        val directory=directory()
        val queued=ConcurrentLinkedQueue<Runnable>()
        val dispatcher=object:CoroutineDispatcher() {
            override fun dispatch(context:CoroutineContext,block:Runnable) {queued.add(block)}
        }
        val scope=CoroutineScope(Job()+dispatcher)
        try {
            val bitmap=Bitmap.createBitmap(16,16,Bitmap.Config.ARGB_8888)
            val image=FileAvatarAssetStore.fromBitmap(bitmap);bitmap.recycle()
            val store=FileAvatarAssetStore(directory)
            val save=scope.launch{store.save(image)}
            requireNotNull(queued.poll()).run() // Start save, then leave its return to the caller queued.
            val deadline=android.os.SystemClock.uptimeMillis()+5000
            while(queued.isEmpty() && android.os.SystemClock.uptimeMillis()<deadline) android.os.SystemClock.sleep(10)
            assertFalse("IO completion should be queued before cancelling the caller",queued.isEmpty())
            assertEquals(1L,store.revision)
            save.cancel()
            while(!save.isCompleted && android.os.SystemClock.uptimeMillis()<deadline) {
                queued.poll()?.run() ?: android.os.SystemClock.sleep(10)
            }
            assertTrue(save.isCompleted);assertTrue(save.isCancelled)
            assertArrayEquals(image.png,store.load()!!.png)
            assertEquals(1L,store.revision)
            assertTrue(runCatching{store.save(AvatarImage(byteArrayOf(1,2,3)))}.isFailure)
            assertEquals("Rejected writes must not advance the source revision",1L,store.revision)
            store.clear();assertEquals(2L,store.revision);assertNull(store.load())
        } finally {scope.cancel();directory.listFiles()?.forEach{it.delete()};directory.delete()}
    }

}
