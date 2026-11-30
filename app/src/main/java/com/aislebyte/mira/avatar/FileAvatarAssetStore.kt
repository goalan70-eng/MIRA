package com.aislebyte.mira.avatar

import androidx.core.graphics.scale
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.AtomicFile
import com.aislebyte.mira.data.KeystoreCipher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicLong

/** Keeps the selected portrait and its optional expression images in app-private storage. */
class FileAvatarAssetStore(directory: File) : AvatarAssetStore, AvatarExpressionStore, HorrorCandidateStore {
    private val base = File(directory, "selected-avatar.png")
    private val backup = File(directory, "selected-avatar.png.bak")
    private val file = AtomicFile(base)
    private val expressionsFile = AtomicFile(File(directory, "selected-avatar-expressions.bin"))
    private val candidatesFile = AtomicFile(File(directory, "selected-avatar-horror-candidates.bin"))
    private val directedFile = AtomicFile(File(directory, "selected-avatar-horror-directed.bin"))
    private val mutex = Mutex()
    private val cipher = KeystoreCipher("mira_avatar_assets_v1")
    private val committedRevision=AtomicLong()
    val revision:Long get()=committedRevision.get()
    override suspend fun load(): AvatarImage? = mutex.withLock { withContext(Dispatchers.IO) {
        if (!base.exists() && !backup.exists()) return@withContext null
        val stored = readBounded(file, AvatarImage.MAX_BYTES + KeystoreCipher.OVERHEAD + 1)
        val legacy = stored.startsWithPng()
        val bytes = if (legacy) stored else cipher.decrypt(stored, base.name)
        // Only an authenticated marker inside the encrypted file establishes cloud provenance.
        val generated = !legacy && bytes.firstOrNull() == CLOUD_PORTRAIT
        AvatarImage(if (generated) bytes.copyOfRange(1, bytes.size) else bytes, generated).also {
            validate(it)
            if (legacy) writeProtected(file, bytes)
        }
    } }
    override suspend fun save(image: AvatarImage): Unit = mutex.withLock { withContext(Dispatchers.IO) {
        validate(image)
        writeProtected(file, if (image.cloudGenerated) byteArrayOf(CLOUD_PORTRAIT) + image.png else image.png)
        expressionsFile.delete()
        candidatesFile.delete()
        directedFile.delete()
        committedRevision.incrementAndGet()
    } }
    override suspend fun clear(): Unit = mutex.withLock { withContext(Dispatchers.IO) {
        file.delete()
        expressionsFile.delete()
        candidatesFile.delete()
        directedFile.delete()
        committedRevision.incrementAndGet()
        check(!base.exists() && !backup.exists() && !File(base.path + ".new").exists())
        for (stored in listOf(expressionsFile.baseFile, candidatesFile.baseFile, directedFile.baseFile)) {
            check(listOf("", ".new", ".bak").none { File(stored.path + it).exists() })
        }
    } }
    override suspend fun loadExpressions(reference: AvatarImage): Map<AvatarExpression, AvatarImage> =
        mutex.withLock { withContext(Dispatchers.IO) {
            // A missing or damaged expression pack never hides the selected base portrait.
            runCatching {
                val stored = readBounded(expressionsFile, MAX_PACK_BYTES + KeystoreCipher.OVERHEAD)
                val legacy = stored.size >= 4 && stored[0] == 0.toByte()
                val bytes = if (legacy) stored else cipher.decrypt(stored, expressionsFile.baseFile.name)
                DataInputStream(bytes.inputStream()).use { input ->
                    require(input.readInt() == 1)
                    val digest = ByteArray(32).also(input::readFully)
                    if (!digest.contentEquals(digestOf(reference))) return@use emptyMap()
                    val storedCount = input.readInt()
                    val images = readExpressions(input, storedCount)
                    if (legacy || images.size != storedCount) {
                        if (images.isEmpty()) expressionsFile.delete() else writeExpressions(reference, images)
                    }
                    images
                }
            }.getOrDefault(emptyMap())
        } }

    private fun readExpressions(input: DataInputStream, count: Int): Map<AvatarExpression, AvatarImage> {
        require(count in 1..MAX_STORED_ENTRIES)
        return buildMap {
            repeat(count) {
                val name = input.readUTF()
                val size = input.readInt()
                require(size in 1..AvatarImage.MAX_BYTES && size <= input.available())
                if (name in retiredExpressions) {
                    require(input.skipBytes(size) == size)
                } else {
                    val expression = AvatarExpression.valueOf(name)
                    require(expression !in this)
                    val image = AvatarImage(ByteArray(size).also(input::readFully))
                    validate(image)
                    put(expression, image)
                }
            }
            require(input.available() == 0)
        }
    }

    override suspend fun saveExpressions(reference: AvatarImage, images: Map<AvatarExpression, AvatarImage>) =
        mutex.withLock { withContext(Dispatchers.IO) {
            require(images.isNotEmpty())
            images.values.forEach { validate(it) }
            writeExpressions(reference, images)
        } }

    private fun writeExpressions(reference: AvatarImage, images: Map<AvatarExpression, AvatarImage>) {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { data ->
            data.writeInt(1)
            data.write(digestOf(reference))
            data.writeInt(images.size)
            for ((expression, image) in images) {
                data.writeUTF(expression.name)
                data.writeInt(image.png.size)
                data.write(image.png)
            }
        }
        writeProtected(expressionsFile, bytes.toByteArray())
    }

    override suspend fun loadCandidates(reference: AvatarImage): List<AvatarImage> =
        mutex.withLock { withContext(Dispatchers.IO) { readPortraits(candidatesFile, reference) } }

    override suspend fun saveCandidates(reference: AvatarImage, images: List<AvatarImage>) =
        mutex.withLock { withContext(Dispatchers.IO) { writePortraits(candidatesFile, reference, images) } }

    override suspend fun loadDirected(reference: AvatarImage): AvatarImage? =
        mutex.withLock { withContext(Dispatchers.IO) { readPortraits(directedFile, reference).singleOrNull() } }

    override suspend fun saveDirected(reference: AvatarImage, image: AvatarImage) =
        mutex.withLock { withContext(Dispatchers.IO) { writePortraits(directedFile, reference, listOf(image)) } }

    // Missing or damaged horror portraits never hide the selected portrait.
    private fun readPortraits(source: AtomicFile, reference: AvatarImage): List<AvatarImage> = runCatching {
        val stored = readBounded(source, MAX_PACK_BYTES + KeystoreCipher.OVERHEAD)
        DataInputStream(cipher.decrypt(stored, source.baseFile.name).inputStream()).use { input ->
            require(input.readInt() == 1)
            val digest = ByteArray(32).also(input::readFully)
            if (!digest.contentEquals(digestOf(reference))) return@use emptyList()
            val count = input.readInt()
            require(count in 1..HORROR_CANDIDATES)
            List(count) {
                val size = input.readInt()
                require(size in 1..AvatarImage.MAX_BYTES && size <= input.available())
                AvatarImage(ByteArray(size).also(input::readFully)).also { validate(it) }
            }.also { require(input.available() == 0) }
        }
    }.getOrDefault(emptyList())

    private fun writePortraits(destination: AtomicFile, reference: AvatarImage, images: List<AvatarImage>) {
        require(images.size in 1..HORROR_CANDIDATES)
        images.forEach { validate(it) }
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { data ->
            data.writeInt(1)
            data.write(digestOf(reference))
            data.writeInt(images.size)
            for (image in images) {
                data.writeInt(image.png.size)
                data.write(image.png)
            }
        }
        writeProtected(destination, bytes.toByteArray())
    }

    private fun readBounded(source: AtomicFile, maxBytes: Int): ByteArray =
        source.openRead().use { input ->
            val size = input.channel.size()
            require(size in 1L..maxBytes.toLong())
            val bytes = ByteArray(size.toInt())
            DataInputStream(input).readFully(bytes)
            require(input.read() == -1)
            bytes
        }

    private fun writeProtected(destination: AtomicFile, bytes: ByteArray) {
        val encrypted = cipher.encrypt(bytes, destination.baseFile.name)
        val output = destination.startWrite()
        try {
            output.write(encrypted)
            destination.finishWrite(output)
        } catch (failure: Throwable) {
            destination.failWrite(output)
            throw failure
        }
    }

    private fun digestOf(image: AvatarImage): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(image.png)

    companion object {
        // Version 1 packs may contain all five historical entries.
        private const val CLOUD_PORTRAIT: Byte = 1
        private const val MAX_STORED_ENTRIES = 5
        private val retiredExpressions = setOf("LISTENING", "NEUTRAL", "THINKING")
        private val MAX_PACK_BYTES = MAX_STORED_ENTRIES * AvatarImage.MAX_BYTES + 1024
        private fun ByteArray.startsWithPng(): Boolean = size >= signature.size &&
            signature.indices.all { this[it] == signature[it] }

        private val signature = byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a)
        fun validate(image: AvatarImage) {
            require(image.png.startsWithPng())
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(image.png, 0, image.png.size, bounds)
            require(bounds.outWidth in 1..1536 && bounds.outHeight in 1..1536)
            val decoded = requireNotNull(BitmapFactory.decodeByteArray(image.png, 0, image.png.size))
            decoded.recycle()
        }
        fun fromBitmap(bitmap: Bitmap): AvatarImage {
            require(bitmap.width > 0 && bitmap.height > 0)
            val longest = maxOf(bitmap.width, bitmap.height)
            val scaled = if (longest > 768) {
                val width = (bitmap.width * 768L / longest).toInt().coerceAtLeast(1)
                val height = (bitmap.height * 768L / longest).toInt().coerceAtLeast(1)
                bitmap.scale(width, height, filter = true)
            } else bitmap
            return try {
                val output = ByteArrayOutputStream()
                check(scaled.compress(Bitmap.CompressFormat.PNG, 100, output))
                AvatarImage(output.toByteArray())
            } finally { if (scaled !== bitmap) scaled.recycle() }
        }
    }
}
