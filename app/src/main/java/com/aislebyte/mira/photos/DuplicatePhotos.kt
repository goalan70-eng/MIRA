package com.aislebyte.mira.photos

import android.app.PendingIntent
import android.content.ContentProviderOperation
import android.content.OperationApplicationException
import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.IOException
import java.security.MessageDigest

internal data class DuplicateGroup(val digest: String, val copies: List<PersonPhotoMedia>)
internal data class DuplicateScan(val groups: List<DuplicateGroup>, val unreadable: Int, val compared: Int = 0, val visible: Int = 0)

/**
 * Never fall back to the plain URI: Android blanks location bytes in that stream without changing
 * its length, so photos that differ only there would compare as identical and could be trashed.
 */
private fun ContentResolver.original(uri: Uri): DataInputStream {
    val descriptor = openFileDescriptor(MediaStore.setRequireOriginal(uri), "r") ?: throw IOException()
    return DataInputStream(ParcelFileDescriptor.AutoCloseInputStream(descriptor))
}

private inline fun <T> readable(block: () -> T): T? = try {
    block()
} catch (_: IOException) {
    null
} catch (_: SecurityException) {
    null
} catch (_: UnsupportedOperationException) {
    null
} catch (_: IllegalArgumentException) {
    null
}

private suspend fun digest(resolver: ContentResolver, photo: PersonPhotoMedia): String? {
    val hash = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(64 * 1024)
    return readable {
        resolver.original(photo.source).use { input ->
            var total = 0L
            while (true) {
                currentCoroutineContext().ensureActive()
                val count = input.read(buffer)
                if (count < 0) break
                hash.update(buffer, 0, count)
                total += count
                if (total > photo.bytes) return@use null
            }
            if (total == photo.bytes) Base64.encodeToString(hash.digest(), Base64.NO_WRAP) else null
        }
    }
}

internal suspend fun scanDuplicatePhotos(context: Context): DuplicateScan = withContext(Dispatchers.IO) {
    val rows = listPersonPhotoGallery(context, null)
    var skipped = rows.count { it.bytes <= 0 }
    var compared = 0
    val matches = mutableListOf<DuplicateGroup>()
    for ((size, bucket) in rows.groupBy { it.bytes }) {
        if (size <= 0 || bucket.size < 2) continue
        val byDigest = linkedMapOf<String, MutableList<PersonPhotoMedia>>()
        for (photo in bucket) {
            val hash = digest(context.contentResolver, photo)
            if (hash == null) skipped++ else {
                compared++
                byDigest.getOrPut(hash) { mutableListOf() }.add(photo)
            }
        }
        byDigest.filterValues { it.size > 1 }.forEach { (hash, copies) -> matches += DuplicateGroup(hash, copies) }
    }
    DuplicateScan(matches, skipped, compared, rows.size)
}

internal fun stillActive(resolver: ContentResolver, photo: PersonPhotoMedia): Boolean {
    val columns = arrayOf(MediaStore.MediaColumns.IS_TRASHED, MediaStore.MediaColumns.IS_PENDING,
        MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.GENERATION_MODIFIED)
    return readable {
        resolver.query(photo.source, columns, null, null, null)?.use {
            it.moveToFirst() && it.getInt(0) == 0 && it.getInt(1) == 0 &&
                it.getLong(2) == photo.bytes && it.getLong(3) == photo.generation
        }
    } == true
}

private suspend fun sameOriginal(resolver: ContentResolver, kept: PersonPhotoMedia, copy: PersonPhotoMedia): Boolean {
    if (kept.bytes != copy.bytes || copy.bytes <= 0) return false
    return readable {
        resolver.original(kept.source).use { a ->
            resolver.original(copy.source).use { b ->
                val left = ByteArray(64 * 1024)
                val right = ByteArray(left.size)
                var remaining = kept.bytes
                while (remaining > 0) {
                    currentCoroutineContext().ensureActive()
                    val count = minOf(remaining, left.size.toLong()).toInt()
                    a.readFully(left, 0, count)
                    b.readFully(right, 0, count)
                    if (!left.contentEquals(right)) return false
                    remaining -= count
                }
                a.read() == -1 && b.read() == -1
            }
        }
    } == true
}

private data class CheckedCopies(val keepers: List<PersonPhotoMedia>, val targets: List<PersonPhotoMedia>)

private suspend fun checkedCopies(
    context: Context, groups: List<DuplicateGroup>, selected: Set<Uri>,
): CheckedCopies? {
    if (selected.size !in 1..2000 || personPhotoGalleryAccess(context) == PersonPhotoGalleryAccess.NONE) return null
    val resolver = context.contentResolver
    val targets = mutableListOf<PersonPhotoMedia>()
    val keepers = mutableListOf<PersonPhotoMedia>()
    val seen = mutableSetOf<Uri>()
    for (group in groups) {
        val (chosen, retained) = group.copies.partition { it.source in selected }
        if (chosen.isEmpty()) continue
        if (group.copies.any { !it.source.isMediaStoreImageItem() || it.source != it.trashUri || !seen.add(it.source) }) return null
        val keeper = retained.firstOrNull { stillActive(resolver, it) && digest(resolver, it) == group.digest }
            ?: return null
        for (photo in chosen) {
            if (!stillActive(resolver, photo) || !sameOriginal(resolver, keeper, photo)) return null
        }
        keepers += keeper
        targets += chosen
    }
    if (targets.size != selected.size || (keepers + targets).any { !stillActive(resolver, it) }) return null
    return CheckedCopies(keepers, targets)
}

/** The OS grants temporary write access only. Approval itself must not move a file. */
internal suspend fun duplicateWriteRequest(
    context: Context, groups: List<DuplicateGroup>, selected: Set<Uri>,
): PendingIntent? = withContext(Dispatchers.IO) {
    val checked = checkedCopies(context, groups, selected) ?: return@withContext null
    MediaStore.createWriteRequest(context.contentResolver, checked.targets.map { it.source })
}

/** Verify original bytes after consent, then guard the rows inside MediaStore's batch transaction. */
internal suspend fun trashApprovedDuplicates(
    context: Context, groups: List<DuplicateGroup>, selected: Set<Uri>,
): Boolean = withContext(Dispatchers.IO) {
    val checked = checkedCopies(context, groups, selected) ?: return@withContext false
    trashReviewedPhotos(context.contentResolver, checked.targets, checked.keepers)
}

internal fun trashReviewedPhotos(
    resolver: ContentResolver, targets: List<PersonPhotoMedia>, keepers: List<PersonPhotoMedia> = emptyList(),
): Boolean {
    val operations = ArrayList<ContentProviderOperation>()
    for (photo in keepers + targets) {
        operations += ContentProviderOperation.newAssertQuery(photo.source)
            .withValue(MediaStore.MediaColumns.IS_TRASHED, 0)
            .withValue(MediaStore.MediaColumns.IS_PENDING, 0)
            .withValue(MediaStore.MediaColumns.GENERATION_MODIFIED, photo.generation)
            .withValue(MediaStore.MediaColumns.SIZE, photo.bytes)
            .withExpectedCount(1)
            .build()
    }
    for (target in targets) {
        operations += ContentProviderOperation.newUpdate(target.source)
            .withValue(MediaStore.MediaColumns.IS_TRASHED, 1)
            .withExpectedCount(1)
            .build()
    }
    return try {
        resolver.applyBatch(MediaStore.AUTHORITY, operations)
        true
    } catch (_: OperationApplicationException) {
        false
    }
}
