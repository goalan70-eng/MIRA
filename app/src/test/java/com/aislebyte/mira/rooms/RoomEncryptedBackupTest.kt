package com.aislebyte.mira.rooms

import com.aislebyte.core.Memory
import com.aislebyte.core.Message
import com.aislebyte.core.Provider
import com.aislebyte.core.Role
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class RoomEncryptedBackupTest {
    @get:Rule val temp = TemporaryFolder()

    private val testKey = SecretKeySpec(ByteArray(32) { (it * 7 + 3).toByte() }, "AES")

    private fun testEncrypt(bytes: ByteArray, aad: String): ByteArray {
        val iv = ByteArray(12).also(SecureRandom()::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, testKey, GCMParameterSpec(128, iv))
        cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
        return byteArrayOf(1) + iv + cipher.doFinal(bytes)
    }

    private fun testDecrypt(bytes: ByteArray, aad: String): ByteArray {
        val iv = bytes.copyOfRange(1, 13)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, testKey, GCMParameterSpec(128, iv))
        cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
        return cipher.doFinal(bytes, 13, bytes.size - 13)
    }

    @Test fun exportsEncryptedFilesWithoutPlaintextAndPrunesOverflow() {
        var now = 1_700_000_000_000L
        val root = temp.newFolder("backups")
        val store = RoomEncryptedBackupStore(root, ::testEncrypt, ::testDecrypt) { now += 1_000L; now }
        val secretMsg = "Sensitive-Diary-Entry-98765"
        val secretMem = "Private-Memory-Token-43210"
        val messages = listOf(
            Message("1", 1, Role.USER, secretMsg),
            Message("2", 2, Role.MIRA, "Understood.", Provider.ON_DEVICE),
            Message("3", 3, Role.MEMORY_SOURCE, "Hidden source"),
        )
        val memories = listOf(Memory("mem1", "local", "1", secretMem))

        val first = store.exportRoom(DEFAULT_ROOM, "Personal", messages, memories)
        assertEquals(2, first.messageCount)
        assertEquals(1, first.memoryCount)
        assertTrue(first.sizeBytes > 0L)

        val file = java.io.File(java.io.File(root, DEFAULT_ROOM), first.fileName)
        val raw = file.readBytes().toString(Charsets.UTF_8)
        assertFalse("Plaintext message must never appear on disk", raw.contains(secretMsg))
        assertFalse("Plaintext memory must never appear on disk", raw.contains(secretMem))

        val restored = store.readBackup(DEFAULT_ROOM, first.fileName)
        assertEquals("Personal", restored.roomTitle)
        assertEquals(2, restored.messages.size)
        assertEquals(secretMsg, restored.messages[0].text)
        assertEquals(1, restored.memories.size)
        assertEquals(secretMem, restored.memories[0].text)

        // Export 11 more times -> total 12 exports should prune down to MAX_BACKUPS_PER_ROOM (10)
        repeat(11) { store.exportRoom(DEFAULT_ROOM, "Personal", messages, memories) }
        val listed = store.listBackups(DEFAULT_ROOM)
        assertEquals(RoomEncryptedBackupStore.MAX_BACKUPS_PER_ROOM, listed.size)

        val removed = store.clearBackups(DEFAULT_ROOM)
        assertEquals(RoomEncryptedBackupStore.MAX_BACKUPS_PER_ROOM, removed)
        assertTrue(store.listBackups(DEFAULT_ROOM).isEmpty())
    }

    @Test fun forgettingMemoryRewritesExistingFilesAndPreservesTheirOtherRecords() {
        var now = 1_700_000_000_000L
        val root = temp.newFolder("forget")
        val store = RoomEncryptedBackupStore(root, ::testEncrypt, ::testDecrypt) { ++now }
        val otherRoom = "a".repeat(32)
        val source = Message("source", 1, Role.USER, "Original statement")
        val removed = Memory("forget", "owner", source.id, "Private memory fixture")
        val previous = removed.copy(id = "previous", text = "Previous memory fixture")
        val retained = Memory("retain", "owner", "another-source", "Keep this memory")
        val snapshots = listOf(removed, previous).map { memory ->
            store.exportRoom(DEFAULT_ROOM, "Room", listOf(source), listOf(memory, retained))
        }
        val untouched = store.exportRoom(DEFAULT_ROOM, "Room", listOf(source), listOf(retained))
        val separate = store.exportRoom(otherRoom, null, listOf(source), listOf(removed))
        val directory = File(root, DEFAULT_ROOM)
        val staged = File(directory, "${snapshots.first().fileName}.tmp")
        File(directory, snapshots.first().fileName).copyTo(staged)

        assertEquals(snapshots.mapTo(mutableSetOf()) { it.fileName },
            store.forgetMemories(DEFAULT_ROOM, setOf(removed.id, previous.id)))
        assertTrue(store.forgetMemories(DEFAULT_ROOM, setOf(removed.id, previous.id)).isEmpty())

        assertFalse(staged.exists())
        for (snapshot in snapshots) {
            val restored = store.readBackup(DEFAULT_ROOM, snapshot.fileName)
            assertEquals(snapshot.createdAtMs, restored.createdAtMs)
            assertEquals("Room", restored.roomTitle)
            assertEquals(source.text, restored.messages.single().text)
            assertEquals(DecryptedBackupMemory(retained.id, retained.text, retained.ownerId,
                retained.sourceMessageId, retained.evidence.name), restored.memories.single())
        }
        assertEquals(retained.id, store.readBackup(DEFAULT_ROOM, untouched.fileName).memories.single().id)
        assertEquals(removed.id, store.readBackup(otherRoom, separate.fileName).memories.single().id)
    }

    @Test fun legacyBackupKeepsItsVersionAndChatWhenMemoryConsentIsRevoked() {
        val root = temp.newFolder("legacy")
        val store = RoomEncryptedBackupStore(root, ::testEncrypt, ::testDecrypt)
        val source = Message("a", 1, Role.USER, "Example chat")
        val entry = store.exportRoom(DEFAULT_ROOM, null, listOf(source), listOf(Memory("b", "local", "a", "Example memory")))
        val file = File(File(root, DEFAULT_ROOM), entry.fileName)
        val aad = RoomEncryptedBackupStore.aadFor(DEFAULT_ROOM, entry.fileName)
        val legacy = testDecrypt(file.readBytes(), aad)
        java.nio.ByteBuffer.wrap(legacy).putInt(1)
        file.writeBytes(testEncrypt(legacy, aad))

        assertTrue(store.hasLegacyBackups(DEFAULT_ROOM))
        store.forgetMemories(DEFAULT_ROOM)
        val restored = store.readBackup(DEFAULT_ROOM, entry.fileName)
        assertEquals(1, restored.version)
        assertEquals(source.text, restored.messages.single().text)
        assertTrue(restored.memories.isEmpty())
    }

    @Test fun clearingBackupsFailsWhileAnyEntryRemainsAndCanBeRetried() {
        val root = temp.newFolder("blocked")
        val store = RoomEncryptedBackupStore(root, ::testEncrypt, ::testDecrypt)
        val info = store.exportRoom(DEFAULT_ROOM, null, emptyList(), emptyList())
        val directory = File(root, DEFAULT_ROOM)
        val backup = File(directory, info.fileName)
        val blockingDirectory = File(directory, "blocked").apply { check(mkdir()) }
        val blocker = File(blockingDirectory, "fixture").apply { writeText("fixture") }

        assertThrows(RoomBackupDeletionException::class.java) { store.clearBackups(DEFAULT_ROOM) }
        assertTrue(directory.exists())
        assertTrue(blocker.delete())
        store.clearBackups(DEFAULT_ROOM)
        assertFalse(backup.exists())
        assertFalse(directory.exists())
        assertEquals(0, store.clearBackups(DEFAULT_ROOM))
    }

    @Test fun rejectsInvalidRoomIds() {
        val store = RoomEncryptedBackupStore(temp.newFolder("bad"), ::testEncrypt, ::testDecrypt)
        assertThrows(IllegalArgumentException::class.java) {
            store.exportRoom("../escape", null, emptyList(), emptyList())
        }
        assertThrows(IllegalArgumentException::class.java) {
            store.listBackups("../escape")
        }
        assertThrows(IllegalArgumentException::class.java) {
            store.readBackup(DEFAULT_ROOM, "../evil.enc")
        }
    }

    @Test fun correctionReplacesSupersededTextOnlyInBackupsThatHeldIt() {
        val root = temp.newFolder("update")
        val store = RoomEncryptedBackupStore(root, ::testEncrypt, ::testDecrypt)
        val source = Message("m1", 1, Role.USER, "Original chat")
        val original = Memory("mem-1", "owner", source.id, "Sensitive old text")
        val backup = store.exportRoom(DEFAULT_ROOM, "Work", listOf(source), listOf(original))
        val unrelated = store.exportRoom(DEFAULT_ROOM, "Work", listOf(source), emptyList())
        val corrected = Memory("mem-2", "owner", source.id, "Safe corrected text", supersedes = "mem-1", previousIds = setOf("mem-1"))

        val holders = store.forgetMemories(DEFAULT_ROOM, original.lineageIds)
        // The state a failed database write leaves behind: no superseded or unsaved text.
        assertTrue(store.readBackup(DEFAULT_ROOM, backup.fileName).memories.isEmpty())
        repeat(2) { store.restoreMemory(DEFAULT_ROOM, holders, corrected) }

        val restored = store.readBackup(DEFAULT_ROOM, backup.fileName)
        assertEquals("mem-2", restored.memories.single().id)
        assertEquals("Safe corrected text", restored.memories.single().text)
        assertTrue(store.readBackup(DEFAULT_ROOM, unrelated.fileName).memories.isEmpty())
        store.forgetMemories(DEFAULT_ROOM, corrected.lineageIds)
        assertTrue(store.readBackup(DEFAULT_ROOM, backup.fileName).memories.isEmpty())
    }

    @Test fun unreadableBackupStopsCleanupInsteadOfReportingSuccess() {
        val root = temp.newFolder("corrupt")
        val store = RoomEncryptedBackupStore(root, ::testEncrypt, ::testDecrypt)
        val info = store.exportRoom(DEFAULT_ROOM, null, emptyList(), listOf(Memory("a", "local", "b", "Example")))
        File(File(root, DEFAULT_ROOM), info.fileName).writeBytes(ByteArray(40) { 1 })

        assertThrows(Exception::class.java) { store.forgetMemories(DEFAULT_ROOM, setOf("a")) }
        store.clearBackups(DEFAULT_ROOM)
        assertTrue(store.listBackups(DEFAULT_ROOM).isEmpty())
    }
}
