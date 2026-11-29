package com.aislebyte.mira.photos

import android.Manifest
import android.content.ContentResolver
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.OpenableColumns
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.DateTimeException
import java.time.ZoneOffset
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle
import java.util.Locale

// EXIF is normally near the beginning of a JPEG. Never load the full photograph.
private const val MAX_HEADER_BYTES = 512 * 1024
private const val MAX_HEIF_BYTES = 32L * 1024 * 1024
private val heifTypes = setOf("image/heic", "image/heif", "image/heic-sequence", "image/heif-sequence")
private val exifIdentifier = byteArrayOf(0x45, 0x78, 0x69, 0x66, 0, 0)
private val littleEndianTiff = byteArrayOf(0x49, 0x49, 0x2a, 0)
private val bigEndianTiff = byteArrayOf(0x4d, 0x4d, 0, 0x2a)
private val cameraTimestamp = DateTimeFormatter.ofPattern("uuuu:MM:dd HH:mm:ss", Locale.ROOT)
    .withResolverStyle(ResolverStyle.STRICT)
private val localDocuments = setOf(
    "com.android.externalstorage.documents",
    "com.android.providers.downloads.documents",
    "com.android.providers.media.documents",
)

private fun isLocalQuizSource(context: Context, uri: Uri): Boolean {
    if (uri.scheme != ContentResolver.SCHEME_CONTENT || uri.query != null || uri.fragment != null) return false
    val authority = uri.encodedAuthority ?: return false
    if (!uri.isMediaStoreImageItem() &&
        !(authority in localDocuments && uri.pathSegments.size == 2 && uri.pathSegments.first() == "document")
    ) return false
    val provider = context.packageManager.resolveContentProvider(authority, 0) ?: return false
    return provider.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0
}

private inline fun <T> readAvailable(block: () -> T): T? = try {
    block()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: java.io.IOException) {
    null
} catch (_: RuntimeException) {
    // Providers can revoke access between picker selection, query and descriptor open.
    null
}

private data class PhotoHeader(val exif: ExifInterface?)

// HEIF stores its EXIF item at an arbitrary offset. Let the media framework locate it,
// then give ExifInterface only the verified metadata range, without decoding image pixels.
private fun ContentResolver.readHeifHeader(uri: Uri): PhotoHeader? {
    val descriptor = openFileDescriptor(uri, "r") ?: return null
    return ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { input ->
        val size = descriptor.statSize
        if (size == 0L) return@use null
        if (size !in 1..MAX_HEIF_BYTES) return@use PhotoHeader(null)
        val exif = readAvailable {
            MediaMetadataRetriever().use metadata@{ reader ->
                reader.setDataSource(descriptor.fileDescriptor, 0, size)
                val offset = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_EXIF_OFFSET)?.toLongOrNull()
                val length = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_EXIF_LENGTH)?.toIntOrNull()
                if (length == null || length !in 8..MAX_HEADER_BYTES ||
                    offset == null || offset !in 0..(size - length)) return@metadata null
                input.channel.position(offset)
                val bytes = ByteArray(length)
                DataInputStream(input).readFully(bytes)
                val tiffPrefix = bytes.copyOfRange(0, 4)
                val payload = when {
                    bytes.copyOfRange(0, 6).contentEquals(exifIdentifier) -> bytes
                    // Some containers point directly at the TIFF header.
                    tiffPrefix.contentEquals(littleEndianTiff) || tiffPrefix.contentEquals(bigEndianTiff) ->
                        exifIdentifier + bytes
                    else -> return@metadata null
                }
                ExifInterface(payload.inputStream(), ExifInterface.STREAM_TYPE_EXIF_DATA_ONLY)
            }
        }
        PhotoHeader(exif)
    }
}

private fun ContentResolver.readSeekableExifHeader(uri: Uri): PhotoHeader? {
    val descriptor = openFileDescriptor(uri, "r") ?: return null
    return try {
        val size = descriptor.statSize
        if (size == 0L) null
        else if (size !in 1..MAX_HEIF_BYTES) PhotoHeader(null)
        else PhotoHeader(readAvailable { ExifInterface(descriptor.fileDescriptor) })
    } finally {
        descriptor.close()
    }
}

private fun ContentResolver.readHeader(uri: Uri, mimeType: String): PhotoHeader? = readAvailable {
    if (mimeType in heifTypes) return@readAvailable readHeifHeader(uri)
    val input = openInputStream(uri) ?: return@readAvailable null
    var isSeekableContainer = false
    val header = try {
        val bytes = ByteArray(MAX_HEADER_BYTES)
        var count = 0
        while (count < bytes.size) {
            val next = input.read(bytes, count, bytes.size - count)
            if (next <= 0) break
            count += next
        }
        if (count < 4) return@readAvailable null
        val isJpeg = bytes[0] == 0xff.toByte() && bytes[1] == 0xd8.toByte()
        val isPng = bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() && bytes[2] == 0x4e.toByte() && bytes[3] == 0x47.toByte()
        val isWebp = count >= 12 &&
            bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() && bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() && bytes[10] == 'B'.code.toByte() && bytes[11] == 'P'.code.toByte()
        if (!isJpeg && !isPng && !isWebp) return@readAvailable PhotoHeader(null)
        // WebP EXIF and PNG trailing eXIf chunks frequently live past the first 512 KiB.
        if ((isWebp || isPng) && count == bytes.size) {
            isSeekableContainer = true
            null
        } else {
            PhotoHeader(readAvailable { ExifInterface(ByteArrayInputStream(bytes, 0, count)) })
        }
    } finally {
        input.close()
    }
    if (isSeekableContainer) readSeekableExifHeader(uri) ?: PhotoHeader(null) else header
}

private fun ExifInterface.cameraDay(): LocalDate? {
    for (tag in listOf(ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_DATETIME_DIGITIZED)) {
        val raw = getAttribute(tag)?.trim() ?: continue
        val normalized = raw.replace('-', ':').replace('/', ':').replace(Regex("""\s+"""), " ")
        val parsed = try {
            LocalDateTime.parse(normalized, cameraTimestamp).toLocalDate().takeIf { it.year > 0 }
        } catch (_: DateTimeParseException) {
            null
        }
        if (parsed != null) return parsed
    }
    return null
}

private fun ExifInterface.coordinates(): FloatArray? = FloatArray(2).takeIf {
    val latRef = getAttribute(ExifInterface.TAG_GPS_LATITUDE_REF)
    val lonRef = getAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF)
    (latRef == "N" || latRef == "S") && (lonRef == "E" || lonRef == "W") &&
        getLatLong(it) && it[0] in -90f..90f && it[1] in -180f..180f
}

private fun captureOffset(value: String?): ZoneOffset? = try {
    value?.trim()?.takeIf { it.matches(Regex("""[+-]\d{2}:\d{2}""")) && it != "-00:00" }?.let(ZoneOffset::of)
} catch (_: DateTimeException) {
    null
}

private fun ContentResolver.mediaCaptureInstant(uri: Uri): Instant? = readAvailable {
    val cursor = query(uri, arrayOf(MediaStore.MediaColumns.DATE_TAKEN), null, null, null) ?: return@readAvailable null
    try {
        if (!cursor.moveToFirst() || cursor.isNull(0)) return@readAvailable null
        cursor.getLong(0).takeIf { it > 0 }?.let(Instant::ofEpochMilli)
    } finally {
        cursor.close()
    }
}

/** Reads only the selected image's capture day. The caller has validated the local URI. */
internal suspend fun readSelectedCaptureDay(context: Context, uri: Uri): LocalDate? {
    val resolver = context.contentResolver
    val mime = readAvailable { resolver.getType(uri) } ?: return null
    if (!mime.startsWith("image/")) return null
    resolver.readHeader(uri, mime)?.exif?.cameraDay()?.let { return it }
    val mediaUri = if (uri.isMediaStoreImageItem()) uri else
        resolvePersonPhotoMedia(context, listOf(uri)).singleOrNull()?.trashUri
    return mediaUri?.let(resolver::mediaCaptureInstant)?.atZone(ZoneId.systemDefault())?.toLocalDate()
}

/** Read only the local image selected for this quiz. The caller supplies the session's GPS opt-in. */
internal suspend fun readQuizPhoto(
    context: Context,
    uri: Uri,
    includeLocation: Boolean,
    mediaCaptureInstant: (Uri) -> Instant? = context.contentResolver::mediaCaptureInstant,
): QuizPhoto? =
    withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        if (!isLocalQuizSource(context, uri)) return@withContext null
        val mimeType = readAvailable { resolver.getType(uri) } ?: return@withContext null
        if (!mimeType.startsWith("image/")) return@withContext null
        val name = readAvailable {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }
        if (excludedQuizFile(name.orEmpty())) return@withContext null
        val selected = resolver.readHeader(uri, mimeType) ?: return@withContext null
        val locationAllowed = includeLocation && context.checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        var captureDate = selected.exif?.cameraDay()
        var offset = captureOffset(selected.exif?.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL))
            ?: captureOffset(selected.exif?.getAttribute(ExifInterface.TAG_OFFSET_TIME_DIGITIZED))
        var coordinates = if (locationAllowed) selected.exif?.coordinates() else null
        if (captureDate == null || (locationAllowed && coordinates == null)) {
            val mediaUri = if (uri.isMediaStoreImageItem()) uri else
                resolvePersonPhotoMedia(context, listOf(uri)).singleOrNull()?.trashUri
            if (mediaUri != null) {
                if (locationAllowed && coordinates == null) {
                    // Opening the equivalent row checks actual access, including selected-only and owned rows.
                    val canRead = mediaUri == uri || readAvailable {
                        resolver.openFileDescriptor(mediaUri, "r")?.use { true }
                    } == true
                    if (canRead) {
                        val original = resolver.readHeader(MediaStore.setRequireOriginal(mediaUri), mimeType)?.exif
                        coordinates = original?.coordinates()
                        captureDate = captureDate ?: original?.cameraDay()
                        offset = offset
                            ?: captureOffset(original?.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL))
                            ?: captureOffset(original?.getAttribute(ExifInterface.TAG_OFFSET_TIME_DIGITIZED))
                    }
                }
                // A MediaStore instant alone cannot identify the local calendar day on a trip.
                captureDate = captureDate ?: offset?.let { mediaCaptureInstant(mediaUri)?.atOffset(it)?.toLocalDate() }
            }
        }
        if (captureDate == null && coordinates == null) return@withContext null
        QuizPhoto(uri.toString(), captureDate, coordinates?.get(0)?.toDouble(), coordinates?.get(1)?.toDouble())
    }
