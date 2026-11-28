package com.aislebyte.mira

import android.os.Bundle
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.core.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.UUID

class KoreanMemoryJourneyTest {
    private class RamStore(var snapshot: StoredData) : LocalStore {
        override suspend fun load() = snapshot
        override suspend fun save(data: StoredData) { snapshot = data }
    }

    @Test fun offlineFixtureExercisesTheSameRecallAndWithdrawalChecks() = runBlocking {
        val fixture = object : PrivateDialogueEngine {
            override suspend fun status() = Availability.AVAILABLE
            override suspend fun reply(context: DialogueContext): DialogueResult {
                val prompt = DialoguePrompt.prepare(context)
                return DialogueResult.Generated(context.memories.singleOrNull()?.text ?: "알겠어요.",
                    Provider.ON_DEVICE, prompt.memorySourceIds)
            }
        }
        exercise(fixture)
    }

    /** Explicit hardware probe. The real Firebase engine checks SDK inferenceSource on every reply. */
    @Test fun realKoreanConversationRecallsAnAuthorizedSource() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("verifyLocalInference") == "true")
        assertFalse(BuildConfig.CLOUD_ENABLED || BuildConfig.AVATAR_CLOUD_ENABLED)
        val app = instrumentation.targetContext.applicationContext as MiraApplication
        assertTrue(app.firebaseReady)
        ActivityScenario.launch(MainActivity::class.java).use {
            val engine = app.localEngine
            val original = engine.stableSelected.value
            try {
                val stable = args.getString("verifyLocalStable") == "true"
                engine.selectStable(stable)
                val status = withTimeout(30_000) { engine.status() }
                instrumentation.sendStatus(0, Bundle().apply {
                    putString("memory_probe_model_option", if (stable) "STABLE" else "PREVIEW_FAST")
                    putString("memory_probe_availability", status.name)
                    putBoolean("korean_source_recall_verified", false)
                })
                assumeTrue("On-device model unavailable; no inference verified", status == Availability.AVAILABLE)
                exercise(engine)
                instrumentation.sendStatus(0, Bundle().apply { putBoolean("korean_source_recall_verified", true) })
            } finally { engine.selectStable(original) }
        }
    }

    private suspend fun exercise(engine: PrivateDialogueEngine) {
        val store = RamStore(StoredData(language = Language.KO, consent = Consent(history = true, memory = true, recall = true)))
        suspend fun open() = ChatSession(store, engine).also { it.initialize() }
        suspend fun reply(session: ChatSession, text: String, id: String): Message {
            session.send(text, id)
            val records = session.state.value.data.messages
            val turn = records.single { it.id == id }.turn
            val answer = records.singleOrNull { it.role == Role.MIRA && it.turn == turn }
            assertTrue("No on-device answer for $id", answer?.provider == Provider.ON_DEVICE)
            return requireNotNull(answer).also {
                assertTrue("No Korean text for $id", it.text.any { ch -> ch in '가'..'힣' })
            }
        }
        val marker = "달빛수달" + UUID.randomUUID().toString().filter(Char::isDigit).take(4)
        val first = open()
        reply(first, "내 산책 모임의 별칭은 ${marker}야. 한국어로 짧게 대답해 줘.", "source")
        first.remember("source")
        assertEquals("source", store.snapshot.memories.single().sourceMessageId)

        // Synthetic intervening turns move the source and its reply out of the recent dialogue window.
        val base = store.snapshot
        val filler = (0 until 5).flatMap { i ->
            val turn = base.nextTurn + i
            listOf(Message("u$i", turn, Role.USER, "오늘 하루는 어땠어?"),
                Message("a$i", turn, Role.MIRA, "조용한 하루였어."))
        }
        val older = base.copy(messages = base.messages + filler, nextTurn = base.nextTurn + 5)
        val question = "내 산책 모임의 별칭은 뭐였지? 기억하면 정확한 별칭을, 모르면 모른다고 한국어로 답해 줘."
        store.snapshot = older
        val authorized = open()
        val answer = reply(authorized, question, "recall")
        assertTrue("Authorized fact missing", marker in answer.text.filterNot(Char::isWhitespace))
        assertEquals(listOf("source"), authorized.state.value.data.memorySourcesFor(answer).map { it.sourceMessageId })

        // Start at the identical pre-question snapshot so the previous answer cannot leak via recent chat.
        store.snapshot = older
        val revoked = open()
        revoked.updateConsent(ConsentScope.RECALL, false)
        val negative = reply(revoked, question, "withdrawn")
        assertTrue("Withdrawn memory was disclosed", marker !in negative.text.filterNot(Char::isWhitespace))
        assertTrue("Withdrawn source was attached", negative.memorySourceIds.isEmpty())
    }
}
