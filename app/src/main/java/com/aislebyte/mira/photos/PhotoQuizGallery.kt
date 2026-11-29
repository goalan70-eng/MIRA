package com.aislebyte.mira.photos

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.random.Random

internal const val MAX_QUIZ_PHOTOS = 12

// Bound the number of previews inspected per batch, and cap total gallery scan memory.
internal const val MAX_QUIZ_CANDIDATES = MAX_QUIZ_PHOTOS * 4
private const val MAX_GALLERY_SCAN_URIS = 4_000

private val messengerOrDownloadFolder = Regex(
    """(?:^|/)(?:downloads?|kakaotalk|kakaotalkdownload|telegram|whatsapp|line|naver|screenshots?)(?:/|$)""",
    RegexOption.IGNORE_CASE,
)
private val cameraPriorityFolder = Regex(
    """(?:^|/)(?:dcim|camera|pictures)(?:/|$)""",
    RegexOption.IGNORE_CASE,
)

internal fun isPriorityQuizFolder(relativePath: String): Boolean {
    if (relativePath.isBlank()) return false
    val normalized = relativePath.replace('\\', '/').lowercase(Locale.ROOT)
    return cameraPriorityFolder.containsMatchIn(normalized) && !messengerOrDownloadFolder.containsMatchIn(normalized)
}

internal suspend fun randomQuizPhotos(context: Context, limit: Int): List<Uri> = withContext(Dispatchers.IO) {
    require(limit in 1..MAX_QUIZ_CANDIDATES)
    if (personPhotoGalleryAccess(context) == PersonPhotoGalleryAccess.NONE) return@withContext emptyList()
    val images = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
    val columns = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.VOLUME_NAME,
        MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.DISPLAY_NAME)
    val chosen = ArrayList<Uri>(limit)
    val filter = "${MediaStore.MediaColumns.IS_PENDING} = 0 AND ${MediaStore.MediaColumns.IS_TRASHED} = 0"
    val cursor = context.contentResolver.query(images, columns, filter, null, null)
    if (cursor != null) {
        try {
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
        } finally {
            cursor.close()
        }
    }
    chosen.shuffled()
}

/**
 * Returns non-excluded gallery image URIs in randomized priority order (camera folders first,
 * then other permitted folders) so random photo quizzes can scan iteratively across batches
 * until the requested number of questions is found.
 */
internal suspend fun prioritizedQuizGalleryPhotos(context: Context): List<Uri> = withContext(Dispatchers.IO) {
    if (personPhotoGalleryAccess(context) == PersonPhotoGalleryAccess.NONE) return@withContext emptyList()
    val images = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
    val columns = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.VOLUME_NAME,
        MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.DISPLAY_NAME)
    val priority = ArrayList<Uri>()
    val others = ArrayList<Uri>()
    val filter = "${MediaStore.MediaColumns.IS_PENDING} = 0 AND ${MediaStore.MediaColumns.IS_TRASHED} = 0"
    val cursor = context.contentResolver.query(images, columns, filter, null, null)
    if (cursor != null) {
        try {
            var prioritySeen = 0L
            var otherSeen = 0L
            val halfLimit = MAX_GALLERY_SCAN_URIS / 2
            while (cursor.moveToNext()) {
                ensureActive()
                val path = cursor.getString(2).orEmpty()
                val name = cursor.getString(3).orEmpty()
                if (excludedQuizFile(path) || excludedQuizFile(name)) continue
                val volume = cursor.getString(1) ?: continue
                val uri = ContentUris.withAppendedId(MediaStore.Images.Media.getContentUri(volume), cursor.getLong(0))
                if (isPriorityQuizFolder(path)) {
                    val slot = if (prioritySeen < halfLimit) prioritySeen else Random.nextLong(prioritySeen + 1L)
                    prioritySeen++
                    if (slot < halfLimit) {
                        if (slot == priority.size.toLong()) priority.add(uri) else priority[slot.toInt()] = uri
                    }
                } else {
                    val slot = if (otherSeen < halfLimit) otherSeen else Random.nextLong(otherSeen + 1L)
                    otherSeen++
                    if (slot < halfLimit) {
                        if (slot == others.size.toLong()) others.add(uri) else others[slot.toInt()] = uri
                    }
                }
            }
        } finally {
            cursor.close()
        }
    }
    priority.shuffle()
    others.shuffle()
    priority + others
}
