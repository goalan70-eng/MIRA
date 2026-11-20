package com.aislebyte.core

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnswerMemorySourcesTest {
    @Test fun sourceIdsFollowRecordsThatFitTheFinalPrompt() = runTest {
        val data = savedMemories("tea in the morning", "tea with milk", "green tea", "black tea", "tea " + "긴 진술 ".repeat(165))
        val store = SnapshotStore(data)
        val session = ChatSession(store, PromptEngine())
        session.initialize()
        session.send("tea?")

        val answer = store.snapshot.messages.last()
        assertEquals(listOf("m3", "m2", "m1"), answer.memorySourceIds)
        assertEquals(listOf("black tea", "green tea", "tea with milk"),
            store.snapshot.memorySourcesFor(answer).map { it.text })

        val restored = ChatSession(store, PromptEngine())
        restored.initialize()
        assertEquals(answer, restored.state.value.data.messages.last())
    }

    @Test fun retryReplacesProvenanceOnlyWhenAReplySucceeds() = runTest {
        var fail = false
        val session = ChatSession(SnapshotStore(savedMemories("green tea")), PromptEngine {
            if (fail) throw IllegalStateException("Simulated inference failure")
        })
        session.initialize()
        session.send("tea?", requestId = "question")
        val first = session.state.value.data.messages.last()
        assertEquals(listOf("m0"), first.memorySourceIds)

        fail = true
        session.retryLastReply("question", first.id)
        assertEquals(first, session.state.value.data.messages.last())
        fail = false

        session.setDemo(true)
        session.retryLastReply("question", first.id)
        val demo = session.state.value.data.messages.last()
        assertEquals(Provider.SCRIPTED_DEMO, demo.provider)
        assertTrue(demo.memorySourceIds.isEmpty())

        session.setDemo(false)
        session.retryLastReply("question", demo.id)
        val result = session.state.value.data.messages.last()
        assertEquals(listOf("m0"), result.memorySourceIds)
        assertTrue(session.state.value.data.memorySourcesFor(first).isEmpty())
    }

    @Test fun correctionRemovesTheOldReferenceWithoutRetrofittingTheNewMemory() = runTest {
        val session = ChatSession(SnapshotStore(savedMemories("green tea")), PromptEngine())
        session.initialize()
        session.send("tea?")
        val before = session.state.value.data.messages.last()
        assertEquals(listOf("m0"), before.memorySourceIds)
        assertTrue(session.correctMemory("m0", "black tea"))
        val data = session.state.value.data
        val after = data.messages.first { it.id == before.id }
        assertEquals(before.text, after.text)
        assertTrue(after.memorySourceIds.isEmpty())
        assertTrue(data.memorySourcesFor(before).isEmpty())
        assertTrue(data.memorySourcesFor(after).isEmpty())

        session.send("tea?")
        val next = session.state.value.data
        assertEquals(listOf("black tea"), next.memorySourcesFor(next.messages.last()).map { it.text })
    }

    @Test fun recallRevocationDropsReferencesAndInvalidatesPendingGeneration() = runTest {
        val store = SnapshotStore(savedMemories("green tea"))
        val pending = CompletableDeferred<Unit>()
        val engine = PromptEngine { context ->
            if (context.messages.last().id == "pending") {
                pending.complete(Unit)
                CompletableDeferred<Unit>().await()
            }
        }
        val session = ChatSession(store, engine)
        session.initialize()
        session.send("tea?", requestId = "previous")
        val before = session.state.value.data.messages.last()
        assertEquals(listOf("m0"), before.memorySourceIds)

        val request = launch { session.send("tea again?", requestId = "pending") }
        pending.await()
        session.updateConsent(ConsentScope.RECALL, false)
        request.join()
        session.updateConsent(ConsentScope.RECALL, true)
        val persisted = store.snapshot
        assertEquals(listOf("green tea"), persisted.memories.map { it.text })
        assertFalse(persisted.messages.any { it.turn == 3L && it.role == Role.MIRA })
        assertTrue(persisted.messages.single { it.role == Role.MIRA }.memorySourceIds.isEmpty())
        assertTrue(persisted.memorySourcesFor(before).isEmpty())
    }

    @Test fun displayRejectsUnverifiedMismatchedOrSupersededRecords() {
        val data = savedMemories("green tea", "black tea", "iced tea", "hot tea")
        val answer = Message("answer", 5, Role.MIRA, "reply", Provider.ON_DEVICE, listOf("m0", "m1", "m2", "m3"))
        val current = data.copy(
            messages = data.messages + answer,
            memories = listOf(
                data.memories[0],
                data.memories[1].copy(supersedes = "m0"),
                data.memories[2].copy(evidence = Evidence.AI_INFERENCE),
                data.memories[3].copy(sourceMessageId = "s2"),
            ),
        )

        assertEquals(listOf("m1"), current.memorySourcesFor(answer).map { it.id })
        assertTrue(current.copy(consent = current.consent.copy(recall = false)).memorySourcesFor(answer).isEmpty())
        val missingSource = current.copy(
            messages = current.messages.filterNot { it.id == "s1" },
            memories = current.memories.filterNot { it.id == "m0" },
        )
        assertTrue(missingSource.memorySourcesFor(answer).isEmpty())
    }

    private class SnapshotStore(var snapshot: StoredData) : LocalStore {
        override suspend fun load() = snapshot
        override suspend fun save(data: StoredData) { snapshot = data }
    }

    private class PromptEngine(private val beforeReply: suspend (DialogueContext) -> Unit = {}) : PrivateDialogueEngine {
        override suspend fun status() = Availability.AVAILABLE
        override suspend fun reply(context: DialogueContext): DialogueResult {
            beforeReply(context)
            val prompt = DialoguePrompt.prepare(context)
            val provider = if (context.demo) Provider.SCRIPTED_DEMO else Provider.ON_DEVICE
            return DialogueResult.Generated("reply", provider, prompt.memorySourceIds)
        }
    }

    private fun savedMemories(vararg statements: String): StoredData {
        val messages = statements.mapIndexed { index, text -> Message("s$index", index + 1L, Role.USER, text) }
        return StoredData(
            messages = messages,
            memories = messages.mapIndexed { index, message ->
                Memory("m$index", "local", message.id, message.text, revision = index + 1L)
            },
            consent = Consent(history = true, memory = true, recall = true),
            revision = Revision(memory = messages.size.toLong()),
            nextTurn = messages.size + 1L,
        )
    }
}
