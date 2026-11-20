package com.aislebyte.mira

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.core.*
import com.aislebyte.mira.data.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class MemoryRecallStorageTest {
    @Test fun encryptedDatabaseReopenPreservesRecallOrderAndCompleteOldSources() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "recall-${UUID.randomUUID()}.db"
        var db = Room.databaseBuilder(context, MiraDatabase::class.java, name).build()
        try {
            val messages = (1L..60L).map { turn -> Message("s$turn", turn, Role.USER, when (turn) {
                1L -> "커피를 오전에 마셔"
                55L -> "커피를 오후에는 마시지 않아"
                else -> "합성 이전 발언 $turn"
            }) }
            val memories = listOf(Memory("old", "local", "s1", messages.first().text, revision = 1), Memory("new", "local", "s55", messages[54].text, revision = 2))
            val data = StoredData(messages = messages, memories = memories, consent = Consent(history = true, memory = true, recall = true), nextTurn = 61)
            val expected = listOf("new", "old")
            assertEquals(expected, MemoryRetrieval.search(data, "커피는?").map { it.id })
            RoomLocalStore(db, KeystoreCipher("mira_instrumentation")).save(data)
            db.close(); db = Room.databaseBuilder(context, MiraDatabase::class.java, name).build()
            val store = RoomLocalStore(db, KeystoreCipher("mira_instrumentation"))
            val reopened = store.load()
            val recalled = MemoryRetrieval.search(reopened, "커피는?")
            assertEquals(expected, recalled.map { it.id })
            val recent = reopened.messages.takeLast(8) + Message("query", 61, Role.USER, "커피는?")
            assertFalse(recent.any { it.id == "s1" })
            val prompt = DialoguePrompt.build(DialogueContext(Stage.COMPANION, Language.KO, recent, recalled, false))
            assertTrue(prompt.contains("커피를 오전에 마셔")); assertTrue(prompt.contains("\"sourceMessageId\":\"s1\""))
            assertTrue(prompt.toByteArray(Charsets.UTF_8).size <= 3072)
            store.save(reopened.copy(consent = reopened.consent.copy(recall = false)))
            assertTrue(MemoryRetrieval.search(store.load(), "커피는?").isEmpty())
            assertEquals(2, store.load().memories.size)
        } finally { db.close(); context.deleteDatabase(name) }
    }
}
