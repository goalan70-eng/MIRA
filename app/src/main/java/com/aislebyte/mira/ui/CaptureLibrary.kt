package com.aislebyte.mira.ui

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.pm.ApplicationInfo
import android.database.DatabaseUtils
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.graphics.scale
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.aislebyte.mira.data.KeystoreCipher
import com.aislebyte.mira.photos.isMediaStoreImageItem
import com.aislebyte.mira.photos.readSelectedCaptureDay
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal data class SavedCapture(
    val id: String,
    val name: String,
    val lines: List<ScreenshotTextLine>,
    val capturedOn: LocalDate? = null,
)

internal class CaptureLibrary(context: Context) {
    private val app = context.applicationContext
    private val database = File(app.noBackupFilesDir, "capture-library-v1.db")
    private val cipher = KeystoreCipher("mira_capture_library_v1")
    val entries: StateFlow<List<SavedCapture>> = captures.asStateFlow()

    suspend fun load() = withContext(Dispatchers.IO) {
        lock.withLock { open().use { captures.value = snapshot(it) } }
    }

    suspend fun add(uri: Uri) = withContext(Dispatchers.IO) {
        lock.withLock {
            require(isLocalImage(uri)) { "기기에 저장된 이미지를 선택해 주세요." }
            val resolver = app.contentResolver
            val size = resolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
            require(size != null && size in 1L..MAX_SOURCE_BYTES) { "이미지 크기를 확인할 수 없거나 너무 큽니다." }
            open().use { db ->
                val count = DatabaseUtils.longForQuery(db, "SELECT count(*) FROM captures", null)
                require(count < MAX_CAPTURES) { "보관함이 가득 찼습니다." }
                val used = DatabaseUtils.longForQuery(db, "SELECT coalesce(sum(length(pixels)), 0) FROM captures", null)
                val budget = minOf(MAX_IMAGE_BYTES.toLong(), MAX_LIBRARY_BYTES - used - KeystoreCipher.OVERHEAD)
                require(budget > 0) { "보관함이 가득 찼습니다." }
                val bitmap = decodeSettingsScreenshot(resolver, uri)
                val id = UUID.randomUUID().toString()
                val values = try {
                    val rawLines = readScreenshotLines(bitmap)
                    val encoded = encodeCapturePreview(bitmap, budget.toInt())
                    val scaledLines = scaleScreenshotLines(
                        rawLines,
                        encoded.width.toFloat() / bitmap.width.coerceAtLeast(1),
                        encoded.height.toFloat() / bitmap.height.coerceAtLeast(1),
                    )
                    val item = SavedCapture(id, displayName(resolver, uri), scaledLines, readSelectedCaptureDay(app, uri))
                    val meta = encodeMetadata(item)
                    currentCoroutineContext().ensureActive()
                    ContentValues().apply {
                        put("id", id)
                        put("metadata", cipher.encrypt(meta, "capture-meta:$id"))
                        put("pixels", cipher.encrypt(encoded.bytes, "capture-image:$id"))
                    }
                } finally {
                    // ML Kit owns the bitmap until its asynchronous task finishes if OCR is cancelled.
                    if (currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive != false) bitmap.recycle()
                }
                update(db) { db.insertOrThrow("captures", null, values) }
            }
        }
    }

    suspend fun image(id: String): Bitmap? = withContext(Dispatchers.IO) {
        lock.withLock {
            open().use { db ->
                val size = DatabaseUtils.longForQuery(db,
                    "SELECT coalesce((SELECT length(pixels) FROM captures WHERE id = ?), 0)", arrayOf(id))
                if (size == 0L) return@use null
                require(size in 1L..(MAX_IMAGE_BYTES + KeystoreCipher.OVERHEAD).toLong())
                // A full screenshot can exceed Android's cursor window. Read the bound blob via a descriptor.
                val encoded = db.compileStatement("SELECT pixels FROM captures WHERE id = ?").use { sql ->
                    sql.bindString(1, id)
                    val descriptor = checkNotNull(sql.simpleQueryForBlobFileDescriptor())
                    DataInputStream(ParcelFileDescriptor.AutoCloseInputStream(descriptor)).use { input ->
                        ByteArray(size.toInt()).also(input::readFully)
                    }
                }
                val png = cipher.decrypt(encoded, "capture-image:$id")
                checkNotNull(BitmapFactory.decodeByteArray(png, 0, png.size))
            }
        }
    }

    suspend fun remove(id: String) = withContext(Dispatchers.IO) {
        lock.withLock { open().use { db -> update(db) { db.delete("captures", "id = ?", arrayOf(id)) } } }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        lock.withLock {
            open().use { db -> update(db) { db.delete("captures", null, null) } }
            cipher.deleteKey()
        }
    }

    private fun isLocalImage(uri: Uri): Boolean {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT || uri.encodedAuthority != uri.authority ||
            uri.query != null || uri.fragment != null) return false
        val authority = uri.authority ?: return false
        if (!uri.isMediaStoreImageItem()) {
            if (authority !in localDocumentProviders ||
                uri.pathSegments.size != 2 || uri.pathSegments.first() != "document") return false
        }
        val provider = app.packageManager.resolveContentProvider(authority, 0) ?: return false
        return provider.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0
    }

    private fun displayName(resolver: ContentResolver, uri: Uri): String {
        val raw = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
        return raw.orEmpty().take(160).filterNot(Char::isISOControl).trim().ifBlank { "Image" }
    }

    private fun open(): SQLiteDatabase {
        val db = SQLiteDatabase.openOrCreateDatabase(database, null)
        try {
            db.compileStatement("PRAGMA secure_delete = ON").use { check(it.simpleQueryForLong() == 1L) }
            db.execSQL("CREATE TABLE IF NOT EXISTS captures (id TEXT PRIMARY KEY, metadata BLOB NOT NULL, pixels BLOB NOT NULL)")
            return db
        } catch (failure: Throwable) {
            db.close()
            throw failure
        }
    }

    private fun update(db: SQLiteDatabase, change: () -> Unit) {
        db.beginTransaction()
        val next = try {
            change()
            snapshot(db).also { db.setTransactionSuccessful() }
        } finally {
            db.endTransaction()
        }
        captures.value = next
    }

    private fun snapshot(db: SQLiteDatabase): List<SavedCapture> = buildList {
        val rows = db.rawQuery("SELECT id, metadata FROM captures ORDER BY rowid DESC", null)
        try {
            while (rows.moveToNext()) {
                check(size < MAX_CAPTURES)
                val id = rows.getString(0)
                val encrypted = rows.getBlob(1)
                require(encrypted.size <= MAX_META_BYTES + KeystoreCipher.OVERHEAD)
                add(decodeMetadata(id, cipher.decrypt(encrypted, "capture-meta:$id")))
            }
        } finally {
            rows.close()
        }
    }

    private data class EncodedCapturePreview(val bytes: ByteArray, val width: Int, val height: Int)

    private fun encodeCapturePreview(bitmap: Bitmap, budget: Int): EncodedCapturePreview {
        for (edge in listOf(2000, 1600, 1200, 800, 480, 240, 120)) {
            val largest = maxOf(bitmap.width, bitmap.height)
            val preview = if (largest <= edge) bitmap else bitmap.scale(
                (bitmap.width.toLong() * edge / largest).toInt().coerceAtLeast(1),
                (bitmap.height.toLong() * edge / largest).toInt().coerceAtLeast(1),
                true,
            )
            try {
                val image = LimitedBuffer(budget)
                if (runCatching { preview.compress(Bitmap.CompressFormat.JPEG, 85, image) }.getOrDefault(false)) {
                    return EncodedCapturePreview(image.toByteArray(), preview.width, preview.height)
                }
            } finally {
                if (preview !== bitmap) preview.recycle()
            }
        }
        error("Capture preview exceeds storage budget")
    }

    companion object {
        private val lock = Mutex()
        private val captures = MutableStateFlow<List<SavedCapture>>(emptyList())
        private val localDocumentProviders = setOf(
            "com.android.externalstorage.documents",
            "com.android.providers.downloads.documents",
            "com.android.providers.media.documents",
        )
        private const val MAX_CAPTURES = 32
        private const val MAX_SOURCE_BYTES = 32L * 1024 * 1024
        private const val MAX_IMAGE_BYTES = 8 * 1024 * 1024
        private const val MAX_LIBRARY_BYTES = 96L * 1024 * 1024
        private const val MAX_META_BYTES = 128 * 1024
        private const val MAX_LINES = 1000
        private const val MAX_WORDS_PER_LINE = 512

        private fun encodeMetadata(item: SavedCapture): ByteArray {
            val buffer = LimitedBuffer(MAX_META_BYTES)
            DataOutputStream(buffer).use { out ->
                out.writeUTF(item.name)
                require(item.lines.size <= MAX_LINES)
                out.writeInt(item.lines.size)
                for (line in item.lines) {
                    out.writeUTF(line.text)
                    out.writeBounds(line.bounds)
                    out.writeInt(line.blockIndex)
                    require(line.words.size <= MAX_WORDS_PER_LINE)
                    out.writeInt(line.words.size)
                    for (word in line.words) {
                        out.writeUTF(word.text)
                        out.writeBounds(word.bounds)
                    }
                }
                item.capturedOn?.let { out.writeLong(it.toEpochDay()) }
            }
            return buffer.toByteArray()
        }

        internal fun decodeMetadata(id: String, bytes: ByteArray): SavedCapture = DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            val name = input.readUTF()
            val lines = List(input.readInt().also { require(it in 0..MAX_LINES) }) {
                val text = input.readUTF()
                val bounds = input.readBounds()
                val block = input.readInt()
                val words = List(input.readInt().also { require(it in 0..MAX_WORDS_PER_LINE) }) {
                    ScreenshotTextWord(input.readUTF(), input.readBounds())
                }
                ScreenshotTextLine(text, bounds, words, block)
            }
            // Older entries end immediately after the OCR lines and have no recorded capture day.
            val capturedOn = if (input.available() == 0) null else LocalDate.ofEpochDay(input.readLong())
            check(input.read() == -1)
            SavedCapture(id, name, lines, capturedOn)
        }

        private fun DataOutputStream.writeBounds(bounds: ScreenshotBounds?) {
            writeBoolean(bounds != null)
            if (bounds != null) {
                writeFloat(bounds.left)
                writeFloat(bounds.top)
                writeFloat(bounds.right)
                writeFloat(bounds.bottom)
            }
        }

        private fun DataInputStream.readBounds(): ScreenshotBounds? =
            if (readBoolean()) ScreenshotBounds(readFloat(), readFloat(), readFloat(), readFloat()) else null

        internal fun scaleScreenshotLines(
            lines: List<ScreenshotTextLine>,
            scaleX: Float,
            scaleY: Float,
        ): List<ScreenshotTextLine> {
            if (scaleX == 1f && scaleY == 1f) return lines
            fun scale(b: ScreenshotBounds?) = b?.let {
                ScreenshotBounds(it.left * scaleX, it.top * scaleY, it.right * scaleX, it.bottom * scaleY)
            }
            return lines.map { line ->
                line.copy(
                    bounds = scale(line.bounds),
                    words = line.words.map { word -> word.copy(bounds = scale(word.bounds)) },
                )
            }
        }
    }
}

private class LimitedBuffer(private val maxBytes: Int) : ByteArrayOutputStream() {
    override fun write(b: Int) {
        if (count >= maxBytes) throw IOException("보관 가능한 크기를 초과했습니다.")
        super.write(b)
    }

    override fun write(bytes: ByteArray, off: Int, len: Int) {
        if (len > maxBytes - count) throw IOException("보관 가능한 크기를 초과했습니다.")
        super.write(bytes, off, len)
    }
}
