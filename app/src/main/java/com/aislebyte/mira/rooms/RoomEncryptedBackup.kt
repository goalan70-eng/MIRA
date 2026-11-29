package com.aislebyte.mira.rooms

import android.content.Context
import com.aislebyte.core.Memory
import com.aislebyte.core.Message
import com.aislebyte.core.Role
import com.aislebyte.mira.data.KeystoreCipher
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.StandardCopyOption
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal data class EncryptedBackupInfo(
    val fileName: String,
    val createdAtMs: Long,
    val sizeBytes: Long,
    val messageCount: Int,
    val memoryCount: Int,
)

internal data class DecryptedBackupMessage(
    val turn: Long,
    val role: String,
    val provider: String,
    val text: String,
)

internal data class DecryptedBackupMemory(
    val id: String,
    val text: String,
    val ownerId: String,
    val sourceMessageId: String,
    val evidence: String,
)

internal class RoomBackupDeletionException(cause: Exception) :
    IOException("Could not delete all room backups", cause)

internal enum class BackupDeletionFailure { MEMORY, ROOM, CONSENT, CORRECTION }

internal enum class MemoryCorrection { SAVED, NOT_SAVED, BACKUP_FAILED, NEEDS_LEGACY_ERASE }

internal data class DecryptedRoomBackup(
    val fileName: String,
    val roomId: String,
    val roomTitle: String,
    val createdAtMs: Long,
    val messages: List<DecryptedBackupMessage>,
    val memories: List<DecryptedBackupMemory>,
    val version: Int = 2,
)

/**
 * Stores AES-GCM Keystore-encrypted room backups strictly inside app-private noBackupFilesDir.
 * Plaintext is never written to disk or logged.
 */
internal class RoomEncryptedBackupStore(
    private val baseDir: File,
    private val encryptBytes: (ByteArray, String) -> ByteArray,
    private val decryptBytes: (ByteArray, String) -> ByteArray,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    constructor(context: Context, cipher: KeystoreCipher = KeystoreCipher(KEY_ALIAS)) : this(
        baseDir = File(context.noBackupFilesDir, DIR_NAME),
        encryptBytes = cipher::encrypt,
        decryptBytes = cipher::decrypt,
    )

    private fun roomDir(roomId: String): File {
        require(validRoomId(roomId)) { "Invalid room id" }
        return File(baseDir, roomId)
    }

    fun exportRoom(
        roomId: String,
        roomTitle: String?,
        messages: List<Message>,
        memories: List<Memory>,
    ): EncryptedBackupInfo {
        val visibleMessages = messages.filterNot { it.role == Role.MEMORY_SOURCE }
        val now = clock()
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US).format(Date(now))
        val fileName = "mira-$stamp.enc"
        val dir = roomDir(roomId)
        if (!dir.exists()) check(dir.mkdirs() || dir.exists()) { "Could not create backup directory" }

        val backup = DecryptedRoomBackup(
            fileName, roomId, roomTitle.orEmpty(), now,
            visibleMessages.map { DecryptedBackupMessage(it.turn, it.role.name, it.provider?.name.orEmpty(), it.text) },
            memories.map(::backupRecord),
        )
        val committedSize = writeBackup(dir, backup)

        pruneOverflow(dir)
        return EncryptedBackupInfo(
            fileName = fileName,
            createdAtMs = now,
            sizeBytes = committedSize,
            messageCount = visibleMessages.size,
            memoryCount = memories.size,
        )
    }

    fun listBackups(roomId: String): List<EncryptedBackupInfo> {
        val dir = roomDir(roomId)
        if (!dir.exists()) return emptyList()
        return dir.listFiles { file -> file.isFile && file.name.endsWith(".enc") }
            .orEmpty()
            .sortedByDescending { it.name }
            .map { file ->
                EncryptedBackupInfo(
                    fileName = file.name,
                    createdAtMs = file.lastModified(),
                    sizeBytes = file.length(),
                    messageCount = -1,
                    memoryCount = -1,
                )
            }
    }

    fun clearBackups(roomId: String): Int {
        val dir = roomDir(roomId)
        try {
            val removed = backupEntries(dir).count { Files.deleteIfExists(it.toPath()) }
            Files.deleteIfExists(dir.toPath())
            return removed
        } catch (failure: Exception) {
            throw RoomBackupDeletionException(failure)
        }
    }

    /** Returns the rewritten backups, so a stored correction can be put back into them. */
    fun forgetMemories(roomId: String, memoryIds: Set<String>? = null): Set<String> {
        val dir = roomDir(roomId)
        val entries = backupEntries(dir)
        // An interrupted encrypted write may leave a staged copy with the old memory.
        entries.filter { it.name.endsWith(".enc.tmp") }.forEach { Files.deleteIfExists(it.toPath()) }
        val rewritten = mutableSetOf<String>()
        for (file in entries.filter { it.name.endsWith(".enc") }) {
            val backup = readBackup(roomId, file.name)
            val retained = if (memoryIds == null) emptyList() else backup.memories.filterNot { it.id in memoryIds }
            if (retained.size != backup.memories.size) {
                writeBackup(dir, backup.copy(memories = retained))
                rewritten += file.name
            }
        }
        return rewritten
    }

    /** Adds a memory to backups whose earlier revision [forgetMemories] already erased. */
    fun restoreMemory(roomId: String, fileNames: Set<String>, memory: Memory) {
        val record = backupRecord(memory)
        for (name in fileNames) {
            val backup = readBackup(roomId, name)
            if (backup.memories.any { it.id == memory.id }) continue
            writeBackup(roomDir(roomId), backup.copy(memories = backup.memories + record))
        }
    }

    private fun backupRecord(memory: Memory) =
        DecryptedBackupMemory(memory.id, memory.text, memory.ownerId, memory.sourceMessageId, memory.evidence.name)

    fun hasLegacyBackups(roomId: String): Boolean =
        backupEntries(roomDir(roomId)).filter { it.name.endsWith(".enc") }
            .any { readBackup(roomId, it.name).version == 1 }

    private fun backupEntries(dir: File): List<File> = try {
        Files.newDirectoryStream(dir.toPath()).use { paths -> paths.map { it.toFile() } }
    } catch (_: NoSuchFileException) {
        emptyList()
    }

    private fun writeBackup(dir: File, backup: DecryptedRoomBackup): Long {
        val aad = aadFor(backup.roomId, backup.fileName)
        val encrypted = encryptBytes(encodePayload(backup), aad)
        val target = File(dir, backup.fileName)
        val temp = File(dir, "${backup.fileName}.tmp")
        try {
            FileOutputStream(temp).use { out ->
                out.write(encrypted)
                out.fd.sync()
            }
            val decoded = decodePayload(decryptBytes(temp.readBytes(), aad), backup.fileName, backup.roomId)
            check(decoded == backup) { "Backup verification failed" }
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            temp.delete()
        }
        return encrypted.size.toLong()
    }

    fun readBackup(roomId: String, fileName: String): DecryptedRoomBackup {
        require(validRoomId(roomId)) { "Invalid room id" }
        require(BACKUP_NAME_PATTERN.matches(fileName)) { "Invalid backup file name" }
        val file = File(roomDir(roomId), fileName)
        require(file.isFile) { "Backup file not found" }
        val decrypted = decryptBytes(file.readBytes(), aadFor(roomId, fileName))
        return decodePayload(decrypted, fileName, roomId)
    }

    private fun pruneOverflow(dir: File) {
        val files = dir.listFiles { file -> file.isFile && file.name.endsWith(".enc") }
            .orEmpty()
            .sortedByDescending { it.name }
        if (files.size > MAX_BACKUPS_PER_ROOM) {
            files.drop(MAX_BACKUPS_PER_ROOM).forEach { it.delete() }
        }
    }

    private fun encodePayload(backup: DecryptedRoomBackup): ByteArray {
        val buffer = ByteArrayOutputStream()
        DataOutputStream(buffer).use { out ->
            out.writeInt(backup.version)
            out.writeUTF(backup.roomId)
            out.writeUTF(backup.roomTitle)
            out.writeLong(backup.createdAtMs)
            out.writeInt(backup.messages.size)
            backup.messages.forEach { msg ->
                out.writeLong(msg.turn)
                out.writeUTF(msg.role)
                out.writeUTF(msg.provider)
                writeLengthPrefixedString(out, msg.text)
            }
            out.writeInt(backup.memories.size)
            backup.memories.forEach { mem ->
                out.writeUTF(mem.id)
                out.writeUTF(mem.ownerId)
                out.writeUTF(mem.sourceMessageId)
                out.writeUTF(mem.evidence)
                writeLengthPrefixedString(out, mem.text)
            }
        }
        return buffer.toByteArray()
    }

    private fun decodePayload(bytes: ByteArray, fileName: String, expectedRoomId: String): DecryptedRoomBackup {
        return DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            val version = input.readInt()
            check(version in 1..2) { "Unexpected backup version" }
            val roomId = input.readUTF()
            check(roomId == expectedRoomId) { "Room id mismatch" }
            val roomTitle = input.readUTF()
            val createdAtMs = input.readLong()
            val msgCount = input.readInt()
            require(msgCount in 0..10_000)
            val messages = List(msgCount) {
                val turn = input.readLong()
                val role = input.readUTF()
                val provider = input.readUTF()
                val text = readLengthPrefixedString(input)
                DecryptedBackupMessage(turn, role, provider, text)
            }
            val memCount = input.readInt()
            require(memCount in 0..10_000)
            val memories = List(memCount) {
                val id = input.readUTF()
                val ownerId = input.readUTF()
                val sourceMessageId = input.readUTF()
                val evidence = input.readUTF()
                val text = readLengthPrefixedString(input)
                DecryptedBackupMemory(id, text, ownerId, sourceMessageId, evidence)
            }
            DecryptedRoomBackup(fileName, roomId, roomTitle, createdAtMs, messages, memories, version)
        }
    }

    private fun writeLengthPrefixedString(out: DataOutputStream, text: String) {
        val raw = text.toByteArray(Charsets.UTF_8)
        out.writeInt(raw.size)
        out.write(raw)
    }

    private fun readLengthPrefixedString(input: DataInputStream): String {
        val len = input.readInt()
        require(len >= 0)
        val raw = ByteArray(len)
        input.readFully(raw)
        return raw.toString(Charsets.UTF_8)
    }

    companion object {
        private const val DIR_NAME = "mira-room-backups"
        private const val KEY_ALIAS = "mira_room_export_v1"
        private val BACKUP_NAME_PATTERN = Regex("""mira-\d{8}-\d{6}-\d{3}\.enc""")
        internal const val MAX_BACKUPS_PER_ROOM = 10

        internal fun aadFor(roomId: String, fileName: String): String = "room-backup:$roomId:$fileName:v1"

    }
}
