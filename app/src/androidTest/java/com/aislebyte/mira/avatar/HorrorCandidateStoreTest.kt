package com.aislebyte.mira.avatar

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class HorrorCandidateStoreTest {
    private fun image(color: Int): AvatarImage {
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        return FileAvatarAssetStore.fromBitmap(bitmap).also { bitmap.recycle() }
    }

    @Test fun candidatesAreEncryptedBoundToTheirPortraitAndRemovedWithIt() = runBlocking {
        val directory = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "candidate-store-test")
        directory.deleteRecursively(); directory.mkdirs()
        try {
            val store = FileAvatarAssetStore(directory)
            val face = image(0xFF336699.toInt())
            val candidates = List(HORROR_CANDIDATES) { image(0xFF000000.toInt() + it * 40) }
            store.save(face)
            store.saveCandidates(face, candidates)
            val loaded = FileAvatarAssetStore(directory).loadCandidates(face)
            assertEquals(candidates.size, loaded.size)
            candidates.zip(loaded).forEach { (saved, read) -> assertArrayEquals(saved.png, read.png) }
            val stored = File(directory, "selected-avatar-horror-candidates.bin").readBytes()
            assertNotEquals("Candidates must not be stored as a plain pack", 0.toByte(), stored.first())
            assertTrue(store.loadCandidates(image(0xFF990000.toInt())).isEmpty())
            store.saveDirected(face, candidates.last())
            assertArrayEquals(candidates.last().png, FileAvatarAssetStore(directory).loadDirected(face)?.png)
            assertNull(store.loadDirected(image(0xFF990000.toInt())))
            store.save(image(0xFF009900.toInt()))
            assertTrue(store.loadCandidates(face).isEmpty())
            assertNull(store.loadDirected(face))
            store.saveCandidates(face, candidates.take(1))
            store.saveDirected(face, candidates.first())
            store.clear()
            assertFalse(File(directory, "selected-avatar-horror-candidates.bin").exists())
            assertFalse(File(directory, "selected-avatar-horror-directed.bin").exists())
        } finally { directory.deleteRecursively() }
    }
}
