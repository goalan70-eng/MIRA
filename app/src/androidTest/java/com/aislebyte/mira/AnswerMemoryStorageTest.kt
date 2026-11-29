package com.aislebyte.mira

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.core.*
import com.aislebyte.mira.data.KeystoreCipher
import com.aislebyte.mira.data.MiraDatabase
import com.aislebyte.mira.data.RoomLocalStore
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AnswerMemoryStorageTest {
    @Test fun migrateV1HistoryThenReopenEncryptedAnswerReferences() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "answer-memory-${UUID.randomUUID()}.db"
        val cipher = KeystoreCipher("mira_instrumentation")
        val source = Message("old-source", 1, Role.USER, "합성 보리차 선호")
        val oldMemory = Memory("legacy-memory", "local", source.id, source.text)
        val legacyReply = Message("old-answer", 1, Role.MIRA, "합성 이전 답변", Provider.ON_DEVICE)
        val newReply = Message("new-answer", 2, Role.MIRA, "합성 새 답변", Provider.ON_DEVICE, listOf(oldMemory.id))

        try {
            createV1(context, name, cipher, source, oldMemory, legacyReply)
            fun open() = Room.databaseBuilder(context, MiraDatabase::class.java, name)
                .addMigrations(MiraDatabase.MIGRATION_1_2, MiraDatabase.MIGRATION_2_3).build()

            val migratedDb = open()
            try {
                val store = RoomLocalStore(migratedDb, cipher)
                val migrated = store.load()
                assertEquals(listOf(source, legacyReply), migrated.messages)
                assertEquals(listOf(oldMemory), migrated.memories)
                store.save(migrated.copy(messages = migrated.messages + newReply, nextTurn = 3))
                val row = migratedDb.dao().allMessages().single { it.id == newReply.id }
                val encryptedIds = requireNotNull(row.memorySourceCipherText)
                assertFalse(encryptedIds.contains(oldMemory.id))
                assertFalse(encryptedIds.contains(oldMemory.text))
            } finally {
                migratedDb.close()
            }

            val reopenedDb = open()
            try {
                val store = RoomLocalStore(reopenedDb, cipher)
                val reopened = store.load()
                assertEquals(newReply, reopened.messages.last())
                assertEquals(listOf(oldMemory), reopened.memorySourcesFor(newReply))
                store.save(reopened.copy(consent = reopened.consent.copy(recall = false)))
                assertNull(reopenedDb.dao().allMessages().single { it.id == newReply.id }.memorySourceCipherText)
                assertEquals(listOf(oldMemory), store.load().memories)
                val lineage = setOf("ancestor-one", "ancestor-two")
                val updated = oldMemory.copy(previousIds = lineage, incompleteLineage = true)
                store.save(store.load().copy(memories = listOf(updated)))
                assertEquals(updated, RoomLocalStore(reopenedDb, cipher).load().memories.single())
                val encrypted = requireNotNull(reopenedDb.dao().allMemories("local").single().lineageCipherText)
                assertTrue(lineage.none { encrypted.contains(it) })
            } finally {
                reopenedDb.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    private fun createV1(
        context: Context, name: String, cipher: KeystoreCipher, source: Message, memory: Memory, answer: Message,
    ) = context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
        db.execSQL("CREATE TABLE messages (id TEXT NOT NULL PRIMARY KEY, turn INTEGER NOT NULL, role TEXT NOT NULL, cipherText TEXT NOT NULL, provider TEXT)")
        db.execSQL("CREATE TABLE memories (id TEXT NOT NULL PRIMARY KEY, ownerId TEXT NOT NULL, sourceMessageId TEXT NOT NULL, cipherText TEXT NOT NULL, evidence TEXT NOT NULL, revision INTEGER NOT NULL, supersedes TEXT)")
        db.execSQL("CREATE INDEX index_memories_ownerId ON memories (ownerId)")
        db.execSQL("CREATE INDEX index_memories_sourceMessageId ON memories (sourceMessageId)")
        db.execSQL("CREATE TABLE settings (id INTEGER NOT NULL PRIMARY KEY, payload TEXT NOT NULL)")
        for (message in listOf(source, answer)) {
            db.execSQL("INSERT INTO messages VALUES (?, ?, ?, ?, ?)", arrayOf<Any?>(
                message.id, message.turn, message.role.name,
                cipher.encrypt(message.text, "message:${message.id}"), message.provider?.name,
            ))
        }
        db.execSQL("INSERT INTO memories VALUES (?, ?, ?, ?, ?, ?, ?)", arrayOf<Any?>(
            memory.id, memory.ownerId, memory.sourceMessageId,
            cipher.encrypt(memory.text, "memory:${memory.id}"), memory.evidence.name, memory.revision, memory.supersedes,
        ))
        val payload = JSONObject().put("ownerId", "local").put("history", true).put("memory", true)
            .put("recall", true).put("horror", false).put("cloudStory", false)
            .put("conversationRevision", 0).put("memoryRevision", 0).put("consentRevision", 0)
            .put("stageRevision", 0).put("generation", 0).put("stage", "ASSISTANT").put("intensity", 0)
            .put("nextTurn", 2).put("nextEventSequence", 1)
        db.execSQL("INSERT INTO settings VALUES (1, ?)", arrayOf(payload.toString()))
        db.version = 1
    }
}
