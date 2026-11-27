package com.aislebyte.mira.photos

import android.Manifest
import android.app.PendingIntent
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.time.ZoneId

internal data class PersonPhotoMedia(
    val source: Uri,
    val trashUri: Uri?,
    val displayName: String? = null,
    val album: PersonPhotoAlbum? = null,
    val highlight: PersonPhotoFaceBounds? = null,
    val bytes: Long = 0,
    val addedSeconds: Long = 0,
    val generation: Long = 0,
)

internal enum class PersonPhotoGalleryAccess { NONE, SELECTED, FULL }

internal fun personPhotoGalleryPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
    )
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

internal fun personPhotoGalleryAccess(context: Context): PersonPhotoGalleryAccess {
    val permissions = personPhotoGalleryPermissions()
    fun granted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    return when {
        granted(permissions.first()) -> PersonPhotoGalleryAccess.FULL
        permissions.size > 1 && granted(permissions.last()) -> PersonPhotoGalleryAccess.SELECTED
        else -> PersonPhotoGalleryAccess.NONE
    }
}

/** MediaStore applies the Android photo selection grant to this query. */
internal suspend fun listPersonPhotoGallery(
    context: Context,
    reference: Uri?,
    filter: PersonPhotoSearchFilter = PersonPhotoSearchFilter(),
): List<PersonPhotoMedia> = withContext(Dispatchers.IO) {
    requirePersonPhotoGalleryAccess(context)
    require(filter.hasValidDates)
    val referenceItem = reference?.let {
        resolvePersonPhotoMedia(context, listOf(it)).singleOrNull()?.trashUri?.mediaStoreItem()
    }
    val dateWindow = filter.dateWindow(ZoneId.systemDefault())
    val gallery = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
    val idColumn = MediaStore.MediaColumns._ID
    val volumeColumn = MediaStore.MediaColumns.VOLUME_NAME
    val nameColumn = MediaStore.MediaColumns.DISPLAY_NAME
    val bucketIdColumn = MediaStore.MediaColumns.BUCKET_ID
    val albumColumn = MediaStore.MediaColumns.BUCKET_DISPLAY_NAME
    val takenColumn = MediaStore.MediaColumns.DATE_TAKEN
    val addedColumn = MediaStore.MediaColumns.DATE_ADDED
    val args = Bundle().apply {
        putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, "${MediaStore.MediaColumns.DATE_ADDED} DESC, $idColumn DESC")
        putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_EXCLUDE)
        putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_EXCLUDE)
    }
    val resolver = context.contentResolver
    val projection = arrayOf(idColumn, volumeColumn, nameColumn, bucketIdColumn, albumColumn, takenColumn, addedColumn,
        MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.GENERATION_MODIFIED)
    checkNotNull(resolver.query(gallery, projection, args, null)).use { cursor ->
        val idIndex = cursor.getColumnIndexOrThrow(idColumn)
        val volumeIndex = cursor.getColumnIndexOrThrow(volumeColumn)
        val nameIndex = cursor.getColumnIndexOrThrow(nameColumn)
        val bucketIdIndex = cursor.getColumnIndexOrThrow(bucketIdColumn)
        val albumIndex = cursor.getColumnIndexOrThrow(albumColumn)
        val takenIndex = cursor.getColumnIndexOrThrow(takenColumn)
        val addedIndex = cursor.getColumnIndexOrThrow(addedColumn)
        val sizeIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
        val generationIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.GENERATION_MODIFIED)
        buildList {
            while (cursor.moveToNext()) {
                ensureActive()
                val id = cursor.getLong(idIndex)
                val volume = cursor.getString(volumeIndex)?.takeIf(volumeNamePattern::matches) ?: continue
                if (id <= 0 || referenceItem?.let { (referenceVolume, referenceId) ->
                        referenceId == id && (referenceVolume == volume || referenceVolume == MediaStore.VOLUME_EXTERNAL)
                    } == true
                ) continue
                if (!dateWindow.includes(cursor.getLong(takenIndex), cursor.getLong(addedIndex))) continue
                val bucketId = cursor.getString(bucketIdIndex)
                val albumName = cursor.getString(albumIndex)
                val album = if (!bucketId.isNullOrEmpty() && !albumName.isNullOrBlank()) {
                    PersonPhotoAlbum(volume, bucketId, albumName)
                } else null
                if (!filter.includesAlbum(album)) continue
                val uri = imageItemUri(volume, id)
                add(PersonPhotoMedia(uri, uri, cursor.getString(nameIndex), album, bytes = cursor.getLong(sizeIndex),
                    addedSeconds = cursor.getLong(addedIndex), generation = cursor.getLong(generationIndex)))
            }
        }
    }
}

/** Request write access to these reviewed rows. Approval by itself does not trash a photo. */
internal suspend fun createPersonPhotoGalleryTrashRequest(
    context: Context,
    reviewed: List<PersonPhotoMedia>,
    selected: Set<Uri>,
): PendingIntent? = withContext(Dispatchers.IO) {
    requirePersonPhotoGalleryAccess(context)
    if (!matchesGallerySelection(reviewed, selected)) return@withContext null
    for (photo in reviewed) {
        ensureActive()
        if (!stillActive(context.contentResolver, photo)) return@withContext null
    }
    platformCall { MediaStore.createWriteRequest(context.contentResolver, selected) }
}

private fun matchesGallerySelection(reviewed: List<PersonPhotoMedia>, selected: Set<Uri>): Boolean =
    selected.size in 1..2000 && reviewed.size == selected.size &&
        reviewed.map { it.source }.toSet() == selected &&
        reviewed.all { it.source == it.trashUri && it.source.isMediaStoreImageItem() }

internal suspend fun trashApprovedPersonPhotos(
    context: Context, reviewed: List<PersonPhotoMedia>, selected: Set<Uri>,
): Boolean = withContext(Dispatchers.IO) {
    personPhotoGalleryAccess(context) != PersonPhotoGalleryAccess.NONE &&
        matchesGallerySelection(reviewed, selected) &&
        trashReviewedPhotos(context.contentResolver, reviewed)
}

private fun requirePersonPhotoGalleryAccess(context: Context) {
    if (personPhotoGalleryAccess(context) == PersonPhotoGalleryAccess.NONE) {
        throw SecurityException("Gallery access is unavailable")
    }
}

private val documentAuthorities = setOf(
    "com.android.providers.media.documents",
    "com.android.externalstorage.documents",
)
private val volumeNamePattern = Regex("[a-z0-9_-]+")

/** Resolves only the items the user selected in the document picker. */
internal suspend fun resolvePersonPhotoMedia(
    context: Context,
    sources: List<Uri>,
): List<PersonPhotoMedia> = withContext(Dispatchers.IO) {
    sources.distinct().mapNotNull { source ->
        ensureActive()
        if (source.scheme != ContentResolver.SCHEME_CONTENT || source.authority.isNullOrEmpty()) {
            return@mapNotNull null
        }
        val equivalent = platformCall {
            when {
                source.authority == MediaStore.AUTHORITY -> source
                source.authority in documentAuthorities && DocumentsContract.isDocumentUri(context, source) ->
                    MediaStore.getMediaUri(context, source)
                else -> null
            }?.let { toMediaStoreImage(context.contentResolver, it) }
        }
        PersonPhotoMedia(source, equivalent)
    }
}

/** Creates a system confirmation for the selected, reviewed items. It does not edit the photos. */
internal fun createPersonPhotoTrashRequest(
    context: Context,
    reviewed: List<PersonPhotoMedia>,
    selected: Set<Uri>,
): PendingIntent? {
    if (selected.isEmpty() || selected.size > 2000) return null
    val reviewRows = reviewed.filter { it.source in selected }
    if (reviewRows.size != selected.size || reviewRows.mapTo(HashSet()) { it.source } != selected) {
        return null
    }
    val targets = linkedSetOf<Uri>()
    for (photo in reviewRows) {
        val target = photo.trashUri?.takeIf { it.isMediaStoreImageItem() } ?: return null
        targets += target
    }
    return platformCall { MediaStore.createTrashRequest(context.contentResolver, targets, true) }
}

private fun toMediaStoreImage(resolver: ContentResolver, uri: Uri): Uri? {
    if (uri.isMediaStoreImageItem()) return uri
    val item = uri.mediaStoreItem() ?: return null
    if (uri != MediaStore.Files.getContentUri(item.first, item.second)) return null

    // ExternalStorageProvider can resolve to a Files row. The system trash request accepts a
    // typed image URI, so verify the row's media type before mapping the same volume and ID.
    val typeColumn = MediaStore.Files.FileColumns.MEDIA_TYPE
    val isImage = resolver.query(uri, arrayOf(typeColumn), null, null, null)?.use {
        it.moveToFirst() && it.getInt(0) == MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE
    } == true
    return if (isImage) imageItemUri(item.first, item.second) else null
}

internal fun Uri.isMediaStoreImageItem(): Boolean {
    val item = mediaStoreItem() ?: return false
    return this == imageItemUri(item.first, item.second)
}

private fun Uri.mediaStoreItem(): Pair<String, Long>? {
    if (scheme != ContentResolver.SCHEME_CONTENT || authority != MediaStore.AUTHORITY) return null
    val volume = pathSegments.firstOrNull()?.takeIf(volumeNamePattern::matches) ?: return null
    val id = lastPathSegment?.toLongOrNull()?.takeIf { it > 0L } ?: return null
    return volume to id
}

private fun imageItemUri(volume: String, id: Long): Uri =
    ContentUris.withAppendedId(MediaStore.Images.Media.getContentUri(volume), id)

private inline fun <T> platformCall(block: () -> T): T? = try {
    block()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: SecurityException) {
    null
} catch (_: IllegalArgumentException) {
    null
} catch (_: IllegalStateException) {
    null
} catch (_: UnsupportedOperationException) {
    null
}

