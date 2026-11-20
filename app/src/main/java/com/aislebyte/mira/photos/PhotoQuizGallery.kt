package com.aislebyte.mira.photos

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.random.Random

internal const val MAX_QUIZ_PHOTOS = 12

// Bound the number of previews inspected even in a large gallery.
internal const val MAX_QUIZ_CANDIDATES = MAX_QUIZ_PHOTOS * 4
internal suspend fun randomQuizPhotos(context: Context, limit: Int): List<Uri> = withContext(Dispatchers.IO) {
    require(limit in 1..MAX_QUIZ_CANDIDATES)
    if (personPhotoGalleryAccess(context) == PersonPhotoGalleryAccess.NONE) return@withContext emptyList()
    val images = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
    val columns = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.VOLUME_NAME,
        MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.DISPLAY_NAME)
    val chosen = ArrayList<Uri>(limit)
    val filter = "${MediaStore.MediaColumns.IS_PENDING} = 0 AND ${MediaStore.MediaColumns.IS_TRASHED} = 0"
    context.contentResolver.query(images, columns, filter, null, null)?.use { cursor ->
        var seen = 0L
        while (cursor.moveToNext()) {
            ensureActive()
            if (excludedQuizFile(cursor.getString(2).orEmpty()) || excludedQuizFile(cursor.getString(3).orEmpty())) continue
            val volume = cursor.getString(1) ?: continue
            val slot = if (seen < limit) seen else Random.nextLong(seen + 1L)
            seen++
            if (slot < limit) {
                val uri = ContentUris.withAppendedId(MediaStore.Images.Media.getContentUri(volume), cursor.getLong(0))
                if (slot == chosen.size.toLong()) chosen.add(uri) else chosen[slot.toInt()] = uri
            }
        }
    }
    chosen.shuffled()
}
