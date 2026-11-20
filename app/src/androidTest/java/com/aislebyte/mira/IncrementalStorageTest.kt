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

@RunWith(AndroidJUnit4::class)
class IncrementalStorageTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun database() = Room.inMemoryDatabaseBuilder(context, MiraDatabase::class.java).build()
    private fun store(db: MiraDatabase) = RoomLocalStore(db, KeystoreCipher("mira_instrumentation"))
    private fun fixture(count: Int = 2, memory: Boolean = true): StoredData {
        val messages = (1..count).map { Message("synthetic-$it", it.toLong(), Role.USER, "합성 발언 $it") }
        val memories = if (memory) listOf(Memory("synthetic-memory", "local", messages.first().id, messages.first().text)) else emptyList()
        return StoredData(messages = messages, memories = memories, consent = Consent(history = true, memory = memory, recall = memory), nextTurn = count + 1L)
    }
    private fun audit(db: MiraDatabase) {
        val sql = db.openHelper.writableDatabase
        sql.execSQL("CREATE TABLE mutation_audit (target TEXT NOT NULL, operation TEXT NOT NULL)")
        for (table in listOf("messages", "memories", "settings")) for (operation in listOf("INSERT", "UPDATE", "DELETE")) {
            sql.execSQL("CREATE TRIGGER audit_${table}_${operation} AFTER $operation ON $table BEGIN INSERT INTO mutation_audit VALUES ('$table', '$operation'); END")
        }
    }
    private fun writes(db: MiraDatabase, target: String? = null): Int {
        val query = if (target == null) "SELECT COUNT(*) FROM mutation_audit" else "SELECT COUNT(*) FROM mutation_audit WHERE target = ?"
        return db.openHelper.readableDatabase.query(query, if (target == null) emptyArray() else arrayOf(target)).use { it.moveToFirst(); it.getInt(0) }
    }
    private fun clearAudit(db: MiraDatabase) = db.openHelper.writableDatabase.execSQL("DELETE FROM mutation_audit")

    @Test fun settingsAndNoOpSavesDoNotRewritePrivateRows() = runBlocking {
        val db = database()
        try {
            val store = store(db); val original = fixture(); store.save(original)
            val messages = db.dao().allMessages(); val memories = db.dao().allMemories("local")
            audit(db)
            store.save(original)
            assertEquals("No-op snapshot should not issue mutations", 0, writes(db))
            store.save(original.copy(stage = Stage.COMPANION, language = Language.EN))
            assertEquals(0, writes(db, "messages")); assertEquals(0, writes(db, "memories"))
            assertEquals(messages, db.dao().allMessages()); assertEquals(memories, db.dao().allMemories("local"))
            assertEquals(Stage.COMPANION, store.load().stage)
        } finally { db.close() }
    }
    @Test fun appendWritesOneRowAndKeepsExistingCiphertexts() = runBlocking {
        val db = database()
        try {
            val store = store(db); val original = fixture(120); store.save(original)
            val messages = db.dao().allMessages(); val memory = db.dao().allMemories("local")
            audit(db)
            val added = Message("synthetic-added", 121, Role.USER, "새 합성 발언")
            val updated = original.copy(messages = original.messages + added, nextTurn = 122)
            store.save(updated)
            assertEquals(1, writes(db, "messages")); assertEquals(0, writes(db, "memories"))
            assertEquals(messages, db.dao().allMessages().take(120)); assertEquals(memory, db.dao().allMemories("local"))
            assertEquals(updated, store.load())
        } finally { db.close() }
    }
    @Test fun correctionOnlyChangesItsSourceAndMemoryRows() = runBlocking {
        val db = database()
        try {
            val store = store(db); val original = fixture(); store.save(original)
            val rows = db.dao().allMessages(); val memory = db.dao().allMemories("local").single()
            audit(db)
            val corrected = original.messages.first().copy(text = "수정한 합성 진술")
            val updated = original.copy(messages = listOf(corrected, original.messages[1]), memories = listOf(original.memories.single().copy(text = corrected.text, revision = 1)))
            store.save(updated)
            assertEquals(1, writes(db, "messages")); assertEquals(1, writes(db, "memories"))
            assertNotEquals(rows.first().cipherText, db.dao().allMessages().first().cipherText)
            assertEquals(rows[1], db.dao().allMessages()[1])
            assertNotEquals(memory.cipherText, db.dao().allMemories("local").single().cipherText)
            assertEquals(updated, store.load())
            val correctedRows = db.dao().allMessages(); val correctedMemory = db.dao().allMemories("local").single()
            clearAudit(db)
            val metadataOnly = updated.copy(messages = listOf(corrected.copy(turn = 0), original.messages[1]), memories = listOf(updated.memories.single().copy(revision = 2)))
            store.save(metadataOnly)
            assertEquals(1, writes(db, "messages")); assertEquals(1, writes(db, "memories"))
            assertEquals(correctedRows.first().cipherText, db.dao().allMessages().first().cipherText)
            assertEquals(correctedMemory.cipherText, db.dao().allMemories("local").single().cipherText)
            assertEquals(metadataOnly, store.load())
        } finally { db.close() }
    }
    @Test fun forgettingMemoryDoesNotRewriteItsCanonicalSource() = runBlocking {
        val db = database()
        try {
            val store = store(db); val original = fixture(); store.save(original)
            val messages = db.dao().allMessages(); audit(db)
            store.save(original.copy(memories = emptyList()))
            assertEquals(0, writes(db, "messages")); assertEquals(1, writes(db, "memories"))
            assertEquals(messages, db.dao().allMessages()); assertTrue(store.load().memories.isEmpty())
        } finally { db.close() }
    }
    @Test fun withdrawnConsentCannotResurrectCachedBodies() = runBlocking {
        val db = database()
        try {
            val store = store(db); val original = fixture(); store.save(original); store.load()
            val withdrawn = original.copy(consent = Consent())
            store.save(withdrawn)
            assertTrue(db.dao().allMessages().isEmpty()); assertTrue(db.dao().allMemories("local").isEmpty())
            store.save(withdrawn.copy(stage = Stage.COMPANION))
            assertTrue(store(db).load().messages.isEmpty()); assertTrue(store(db).load().memories.isEmpty())
        } finally { db.close() }
    }
    @Test fun anotherStoreCannotMakeACacheReuseObsoleteCiphertext() = runBlocking {
        val db = database()
        try {
            val first = store(db); val original = fixture(memory = false); first.save(original)
            val updated = original.copy(messages = listOf(original.messages.first().copy(text = "다른 저장 인스턴스의 합성 진술"), original.messages[1]))
            val second = store(db); second.save(updated)
            val current = db.dao().allMessages(); audit(db)
            first.save(updated)
            assertEquals(current, db.dao().allMessages()); assertEquals(0, writes(db, "messages"))
            assertEquals(updated, store(db).load())
        } finally { db.close() }
    }
    @Test fun tamperInvalidatesCacheButExplicitEmptyErasureStillWorks() = runBlocking {
        val db = database()
        try {
            val store = store(db); val original = fixture(); store.save(original)
            val rows = db.dao().allMessages(); val settings = db.dao().settings()
            db.dao().clearMessages(); db.dao().insertMessages(listOf(rows.first().copy(cipherText = "corrupted-synthetic-ciphertext"), rows[1]))
            assertTrue(runCatching { store.save(original.copy(stage = Stage.COMPANION)) }.isFailure)
            assertEquals(settings, db.dao().settings())
            assertTrue(runCatching { store.load() }.isFailure)
            store.save(StoredData())
            assertTrue(store.load().messages.isEmpty()); assertTrue(store.load().memories.isEmpty())
        } finally { db.close() }
    }
    @Test fun transactionFailureRollsBackAndRetryDiscardsUncommittedCache() = runBlocking {
        val db = database()
        try {
            val store = store(db); val original = fixture(memory = false); store.save(original)
            val rows = db.dao().allMessages(); val settings = db.dao().settings()
            val sql = db.openHelper.writableDatabase
            sql.execSQL("CREATE TRIGGER reject_append BEFORE INSERT ON messages WHEN NEW.id = 'reject-me' BEGIN SELECT RAISE(ABORT, 'synthetic transaction failure'); END")
            val updated = original.copy(stage = Stage.COMPANION, messages = listOf(original.messages.first().copy(text = "수정한 합성 발언"), original.messages[1], Message("reject-me", 3, Role.USER, "합성 추가 발언")), nextTurn = 4)
            assertTrue(runCatching { store.save(updated) }.isFailure)
            assertEquals(rows, db.dao().allMessages()); assertEquals(settings, db.dao().settings())
            sql.execSQL("DROP TRIGGER reject_append")
            store.save(updated); assertEquals(updated, store.load())
        } finally { db.close() }
    }
    @Test fun duplicateSnapshotIdsFailAtomically() = runBlocking {
        val db = database()
        try {
            val store = store(db); val original = fixture(); store.save(original)
            val rows = db.dao().allMessages(); val memories = db.dao().allMemories("local"); val settings = db.dao().settings()
            assertTrue(runCatching { store.save(original.copy(messages = original.messages + original.messages.first())) }.isFailure)
            assertEquals(rows, db.dao().allMessages()); assertEquals(memories, db.dao().allMemories("local")); assertEquals(settings, db.dao().settings())
            assertTrue(runCatching { store.save(original.copy(memories = original.memories + original.memories.single())) }.isFailure)
            assertEquals(rows, db.dao().allMessages()); assertEquals(memories, db.dao().allMemories("local")); assertEquals(settings, db.dao().settings())
        } finally { db.close() }
    }
    @Test fun largeDeletionKeepsTheRetainedRowCiphertext() = runBlocking {
        val db = database()
        try {
            val store = store(db); val original = fixture(1100, memory = false); store.save(original)
            val retained = db.dao().allMessages().last(); audit(db)
            val reduced = original.copy(messages = listOf(original.messages.last()))
            store.save(reduced)
            assertEquals(listOf(retained), db.dao().allMessages())
            assertEquals(1099, writes(db, "messages")); assertEquals(reduced, store.load())
        } finally { db.close() }
    }
}
