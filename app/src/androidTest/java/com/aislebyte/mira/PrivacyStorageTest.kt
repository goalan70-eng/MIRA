package com.aislebyte.mira

import android.os.LocaleList
import androidx.room.Room
import java.util.Locale
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.core.*
import com.aislebyte.mira.data.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PrivacyStorageTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    @Test fun deviceLanguageIsUsedOnlyUntilAnAppLanguageIsStored() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, MiraDatabase::class.java).build()
        try {
            val cipher = KeystoreCipher("mira_instrumentation")
            val english = preferredMiraLanguage(LocaleList(Locale.US, Locale.KOREA))
            val korean = preferredMiraLanguage(LocaleList(Locale.FRENCH, Locale.KOREA))
            assertEquals(Language.EN, english)
            assertEquals(Language.KO, korean)
            assertEquals(Language.EN, preferredMiraLanguage(LocaleList(Locale.JAPAN)))
            val initial = RoomLocalStore(db, cipher, english).load()
            assertEquals(Language.EN, initial.language)
            val message = Message("bilingual-test", 1, Role.USER, "원문 · Original")
            RoomLocalStore(db, cipher, english).save(
                initial.copy(language = Language.KO, messages = listOf(message), consent = Consent(history = true))
            )
            val reopened = RoomLocalStore(db, cipher, english).load()
            assertEquals(Language.KO, reopened.language)
            assertEquals(listOf(message), reopened.messages)
        } finally {
            db.close()
        }
    }

    @Test fun authenticatedEncryptionRoundtripAndRecordBinding() {
        val box = KeystoreCipher("mira_instrumentation")
        val encrypted = box.encrypt("합성 테스트 기억", "record1")
        assertFalse(encrypted.contains("합성"))
        assertEquals("합성 테스트 기억", box.decrypt(encrypted, "record1"))
        assertTrue(runCatching { box.decrypt(encrypted, "record2") }.isFailure)
        val bytes = android.util.Base64.decode(encrypted, android.util.Base64.NO_WRAP)
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
        assertTrue(runCatching { box.decrypt(android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP), "record1") }.isFailure)
    }
    @Test fun roomPersistsOnlyConsentedEncryptedRecordsAndDeletion() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, MiraDatabase::class.java).build()
        try {
            val store = RoomLocalStore(db, KeystoreCipher("mira_instrumentation"))
            val msg = Message("synthetic", 1, Role.USER, "합성 민감 표식")
            val data = StoredData(messages = listOf(msg), consent = Consent(history = true))
            store.save(data)
            assertEquals(msg, store.load().messages.single())
            assertFalse(db.dao().allMessages().single().cipherText.contains(msg.text))
            store.save(data.copy(consent = Consent()))
            assertTrue(store.load().messages.isEmpty())
            assertTrue(db.dao().allMessages().isEmpty())
        } finally { db.close() }
    }
    @Test fun encryptedMemorySurvivesDatabaseReopenAndCorruptRowsCanBeErased() = runBlocking {
        val name = "instrumentation-${java.util.UUID.randomUUID()}.db"
        val cipher = KeystoreCipher("mira_instrumentation")
        var db = Room.databaseBuilder(context, MiraDatabase::class.java, name).build()
        try {
            val msg = Message("source", 1, Role.USER, "합성 보리차 선호")
            val mem = Memory("memory", "local", msg.id, msg.text)
            RoomLocalStore(db, cipher).save(StoredData(messages = listOf(msg), memories = listOf(mem), consent = Consent(history = true, memory = true, recall = true)))
            db.close(); db = Room.databaseBuilder(context, MiraDatabase::class.java, name).build()
            val store = RoomLocalStore(db, cipher)
            assertEquals(mem, store.load().memories.single())
            val row = db.dao().allMessages().single(); db.dao().clearMessages()
            db.dao().insertMessages(listOf(row.copy(cipherText = "corrupted-synthetic-ciphertext")))
            assertTrue(runCatching { store.load() }.isFailure)
            store.save(StoredData()) // Explicit erase does not require a valid decryption key or ciphertext.
            assertTrue(store.load().messages.isEmpty()); assertTrue(store.load().memories.isEmpty())
        } finally { db.close(); context.deleteDatabase(name) }
    }
    @Test fun cancelledReplyIsAbsentAfterEncryptedDatabaseReopens() = runBlocking {
        val name = "instrumentation-cancel-${java.util.UUID.randomUUID()}.db"
        val cipher = KeystoreCipher("mira_instrumentation")
        var db = Room.databaseBuilder(context, MiraDatabase::class.java, name).build()
        var request: Job? = null
        try {
            val actual = RoomLocalStore(db, cipher)
            actual.save(StoredData(consent = Consent(history = true)))
            val written = CompletableDeferred<Unit>()
            val boundary = object : LocalStore {
                override suspend fun load() = actual.load()
                override suspend fun save(data: StoredData) {
                    actual.save(data)
                    if (data.messages.any { it.role == Role.MIRA }) {
                        written.complete(Unit)
                        awaitCancellation()
                    }
                }
            }
            val engine = object : PrivateDialogueEngine {
                override suspend fun status() = Availability.AVAILABLE
                override suspend fun reply(context: DialogueContext) = DialogueResult.Generated("합성 취소 응답", Provider.ON_DEVICE)
            }
            val session = ChatSession(boundary, engine); session.initialize()
            request = launch { session.send("합성 취소 입력", "synthetic-cancel") }
            withTimeout(10_000) { written.await() }
            request.cancelAndJoin()
            assertEquals(Notice.CANCELLED, session.state.value.notice)
            db.close(); db = Room.databaseBuilder(context, MiraDatabase::class.java, name).build()
            val restored = RoomLocalStore(db, cipher).load()
            assertEquals(listOf(Role.USER), restored.messages.map { it.role })
            assertEquals("합성 취소 입력", restored.messages.single().text)
        } finally { request?.cancelAndJoin(); db.close(); context.deleteDatabase(name) }
    }
}
