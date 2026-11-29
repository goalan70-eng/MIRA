package com.aislebyte.core

import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SessionTest {
    private class Store(var saved: StoredData = StoredData()) : LocalStore {
        var fails = false
        var loadFails = false
        var saveGate: CompletableDeferred<Unit>? = null
        override suspend fun load(): StoredData { if (loadFails) error("synthetic decrypt failure"); return saved }
        override suspend fun save(data: StoredData) { saveGate?.await(); if (fails) error("synthetic storage failure"); saved = data }
    }
    private class Engine : PrivateDialogueEngine {
        var gate: CompletableDeferred<DialogueResult>? = null
        var calls = 0
        var seen: DialogueContext? = null
        var result: DialogueResult = DialogueResult.Generated("MIRA의 합성 응답", Provider.ON_DEVICE)
        override suspend fun status() = Availability.AVAILABLE
        override suspend fun reply(context: DialogueContext): DialogueResult { calls++; seen = context; return gate?.await() ?: result }
    }
    private class Planner : AbstractStoryPlanner {
        var calls = 0
        var gate: CompletableDeferred<StoryProposal?>? = null
        var seen: AbstractStoryContext? = null
        override suspend fun propose(context: AbstractStoryContext): StoryProposal? { calls++; seen = context; return gate?.await() ?: StoryProposal(EventType.JEALOUS_GLITCH, 2100, 1) }
    }
    private val consent = Consent(history = true, memory = true, recall = true, horror = true, cloudStory = true)

    @Test fun memoryCorrectionAcknowledgesPersistenceAndCanRetryAfterStorageRecovery() = runTest {
        val store = Store(StoredData(consent = consent))
        val session = ChatSession(store, Engine())
        session.initialize(); session.send("보리차", "source"); session.remember("source")
        val original = session.state.value.data.memories.single()
        store.fails = true
        assertEquals(false, session.correctMemory(original.id, "녹차"))
        assertEquals(original, store.saved.memories.single())
        assertFalse(session.state.value.loaded)
        store.fails = false; session.initialize()
        assertEquals(true, session.correctMemory(original.id, "녹차"))
        assertEquals("녹차", store.saved.memories.single().text)
        assertEquals(false, session.correctMemory(original.id, "다시 수정"))
    }

    @Test fun messagesRemainOrderedAndDuplicateIdIsNotInferredTwice() = runTest {
        val engine = Engine(); val session = ChatSession(Store(), engine); session.initialize()
        session.send("첫째", "one"); session.send("둘째", "two"); session.send("중복", "one")
        assertEquals(listOf(1L, 1L, 2L, 2L), session.state.value.data.messages.map { it.turn })
        assertEquals(listOf(Role.USER, Role.MIRA, Role.USER, Role.MIRA), session.state.value.data.messages.map { it.role })
        assertEquals(2, engine.calls)
    }
    @Test fun followUpReplacesInFlightAnswerAndUsesBothMessages() = runTest {
        val firstReply = CompletableDeferred<DialogueResult>()
        val engine = Engine().apply { gate = firstReply }
        val session = ChatSession(Store(StoredData(consent = consent)), engine)
        session.initialize()
        val first = launch { session.send("첫 질문", "one") }
        runCurrent()
        val latestReply = CompletableDeferred<DialogueResult>()
        engine.gate = latestReply
        val latest = launch { session.send("추가 조건", "two") }
        runCurrent()
        assertTrue(first.isCancelled)
        assertEquals(listOf("one", "two"), engine.seen!!.messages.map { it.id })
        val currentRequest = DialoguePrompt.build(engine.seen!!).substringAfter("\nCURRENT_USER_DATA\n").substringBefore("\nMEMORY_DATA")
        assertTrue(currentRequest.contains("첫 질문"))
        assertTrue(currentRequest.contains("추가 조건"))
        latestReply.complete(DialogueResult.Generated("통합 응답", Provider.ON_DEVICE))
        firstReply.complete(DialogueResult.Generated("이전 응답", Provider.ON_DEVICE))
        latest.join()
        val messages = session.state.value.data.messages
        assertEquals(listOf(1L, 2L, 2L), messages.map { it.turn })
        assertEquals(listOf("첫 질문", "추가 조건", "통합 응답"), messages.map { it.text })
        assertFalse(session.state.value.busy)
    }

    @Test fun retryAfterFailedFollowUpUsesTheOriginalGroupWithoutAddingUserMessages() = runTest {
        val engine = Engine().apply { gate = CompletableDeferred() }
        val store = Store(StoredData(consent = consent, stage = Stage.OBSESSION, intensity = 1))
        val planner = Planner()
        val session = ChatSession(store, engine, planner, cloudBuildEnabled = true)
        session.initialize()
        val first = launch { session.send("다른 AI와 이야기했어", "one") }
        runCurrent()
        engine.gate = null
        engine.result = DialogueResult.Unavailable(Availability.FAILED)
        session.send("세 줄로 말해 줘", "two")
        first.join()
        assertEquals(Notice.FAILED, session.state.value.notice)
        engine.result = DialogueResult.Generated("다시 만든 답변", Provider.ON_DEVICE)
        session.retryLastReply("two", null)
        assertEquals(listOf("one", "two"), engine.seen!!.messages.map { it.id })
        assertEquals(2, engine.seen!!.pendingUserCount)
        assertEquals(listOf(Role.USER, Role.USER, Role.MIRA), store.saved.messages.map { it.role })
        assertEquals(listOf(1L, 2L, 2L), store.saved.messages.map { it.turn })
        assertEquals(0, planner.calls)
        assertNull(session.state.value.effect)
    }

    @Test fun retryKeepsTheExistingReplyOnFailureAndReplacesItOnlyOnSuccess() = runTest {
        val engine = Engine()
        val store = Store(StoredData(consent = consent))
        val session = ChatSession(store, engine)
        session.initialize()
        session.send("첫 질문", "one")
        val original = store.saved.messages.last()
        engine.result = DialogueResult.Unavailable(Availability.FAILED)
        session.retryLastReply("one", original.id)
        assertEquals(original, store.saved.messages.last())

        engine.result = DialogueResult.Generated("새 답변", Provider.ON_DEVICE)
        session.retryLastReply("one", original.id)
        assertEquals(2, store.saved.messages.size)
        assertEquals(original.turn, store.saved.messages.last().turn)
        assertEquals("새 답변", store.saved.messages.last().text)
        assertFalse(engine.seen!!.messages.any { it.id == original.id })
        val calls = engine.calls
        session.retryLastReply("one", original.id)
        assertEquals(calls, engine.calls)
    }

    @Test fun followUpCanSupersedeRetryOfAnAlreadyAnsweredTurn() = runTest {
        val engine = Engine()
        val session = ChatSession(Store(), engine)
        session.initialize()
        session.send("첫 질문", "one")
        val original = session.state.value.data.messages.last()
        engine.gate = CompletableDeferred()
        val retry = launch { session.retryLastReply("one", original.id) }
        runCurrent()
        assertTrue(session.state.value.acceptsChatMessage)
        engine.gate = null
        engine.result = DialogueResult.Generated("두 번째 질문의 답변", Provider.ON_DEVICE)
        session.send("새 질문", "two")
        retry.join()
        assertEquals(1, engine.seen!!.pendingUserCount)
        assertEquals(original, session.state.value.data.messages[1])
        assertEquals(listOf(Role.USER, Role.MIRA, Role.USER, Role.MIRA), session.state.value.data.messages.map { it.role })
    }

    @Test fun switchingModeCancelsPreviousGenerationAndAcceptsFreshSend() = runTest {
        val engine = Engine().apply { gate = CompletableDeferred() }
        val session = ChatSession(Store(), engine)
        session.initialize()
        val first = launch { session.send("이전 모드", "one") }
        runCurrent()
        session.setDemo(true)
        runCurrent()
        assertTrue(first.isCancelled)
        assertFalse(session.state.value.busy)
        engine.gate = null
        engine.result = DialogueResult.Generated("새 모드", Provider.SCRIPTED_DEMO)
        session.send("새 메시지", "two")
        assertEquals(listOf("이전 모드", "새 메시지", "새 모드"), session.state.value.data.messages.map { it.text })
    }
    @Test fun deletingConversationDuringInferencePreventsResurrection() = runTest {
        val engine = Engine().apply { gate = CompletableDeferred() }; val store = Store(StoredData(consent = consent)); val session = ChatSession(store, engine); session.initialize()
        val job = launch { session.send("합성 개인 표식", "one") }; runCurrent(); session.clearConversation()
        engine.gate!!.complete(engine.result); job.join()
        assertTrue(session.state.value.data.messages.isEmpty()); assertTrue(store.saved.messages.isEmpty()); assertNull(session.state.value.effect)
    }
    @Test fun memoryDeletionInvalidatesActiveResponse() = runTest {
        val engine = Engine(); val session = ChatSession(Store(StoredData(consent = consent)), engine); session.initialize()
        session.send("보리차", "one"); session.remember("one")
        engine.gate = CompletableDeferred(); val job = launch { session.send("보리차", "two") }; runCurrent()
        assertEquals(1, engine.seen!!.memories.size)
        session.deleteMemory(session.state.value.data.memories.single().id)
        engine.gate!!.complete(engine.result); job.join()
        assertEquals(1, session.state.value.data.messages.count { it.role == Role.MIRA }); assertTrue(session.state.value.data.memories.isEmpty())
    }
    @Test fun consentWithdrawalInvalidatesResponseAndPurgesDisk() = runTest {
        val engine = Engine().apply { gate = CompletableDeferred() }; val store = Store(StoredData(consent = consent)); val session = ChatSession(store, engine); session.initialize()
        val job = launch { session.send("비공개", "one") }; runCurrent(); session.setConsent(Consent())
        engine.gate!!.complete(engine.result); job.join()
        assertTrue(store.saved.messages.isEmpty()); assertTrue(store.saved.memories.isEmpty()); assertFalse(session.state.value.busy)
        assertFalse(session.state.value.data.messages.any { it.role == Role.MIRA })
    }
    @Test fun stageChangeInvalidatesOldPersonalityResponse() = runTest {
        val engine = Engine().apply { gate = CompletableDeferred() }; val session = ChatSession(Store(), engine); session.initialize()
        val job = launch { session.send("안녕", "one") }; runCurrent(); session.setStage(Stage.COMPANION)
        engine.gate!!.complete(engine.result); job.join()
        assertEquals(Stage.COMPANION, session.state.value.data.stage); assertFalse(session.state.value.data.messages.any { it.role == Role.MIRA })
    }
    @Test fun explicitCancelDiscardsDelayedResponse() = runTest {
        val engine = Engine().apply { gate = CompletableDeferred() }; val session = ChatSession(Store(), engine); session.initialize()
        val job = launch { session.send("안녕", "one") }; runCurrent(); session.cancel()
        engine.gate!!.complete(engine.result); job.join()
        assertFalse(session.state.value.busy); assertEquals(Notice.CANCELLED, session.state.value.notice)
        assertEquals(1, session.state.value.data.messages.size)
    }
    @Test fun cancelledCoroutineReleasesBusyState() = runTest {
        val engine = Engine().apply { gate = CompletableDeferred() }; val session = ChatSession(Store(), engine); session.initialize()
        val job = launch { session.send("안녕", "one") }; runCurrent(); job.cancelAndJoin()
        assertFalse(session.state.value.busy)
    }
    @Test fun timeoutDoesNotCreateGeneratedMessage() = runTest {
        val engine = Engine().apply { gate = CompletableDeferred() }; val session = ChatSession(Store(), engine); session.initialize()
        val job = launch { session.send("안녕", "one") }; runCurrent(); advanceTimeBy(30_001); runCurrent(); job.join()
        assertEquals(Notice.FAILED, session.state.value.notice); assertFalse(session.state.value.busy)
        assertEquals(1, session.state.value.data.messages.size)
    }
    @Test fun unavailableDeviceNeverCallsCloudPlanner() = runTest {
        val engine = Engine().apply { result = DialogueResult.Unavailable(Availability.UNAVAILABLE) }; val planner = Planner()
        val session = ChatSession(Store(StoredData(consent = consent)), engine, planner, true); session.initialize(); session.send("개인 문장", "one")
        assertEquals(0, planner.calls); assertEquals(Notice.LOCAL_UNAVAILABLE, session.state.value.notice)
        assertFalse(session.state.value.data.messages.any { it.role == Role.MIRA })
    }
    @Test fun noConsentMeansNoPersistedHistory() = runTest {
        val store = Store(); val session = ChatSession(store, Engine()); session.initialize(); session.send("휘발성 대화", "one")
        assertEquals(2, session.state.value.data.messages.size); assertTrue(store.saved.messages.isEmpty())
        session.remember("one"); assertEquals(Notice.MEMORY_REQUIRES_CONSENT, session.state.value.notice)
    }
    @Test fun explicitMemoryCorrectionHasNewUserSource() = runTest {
        val session = ChatSession(Store(StoredData(consent = consent)), Engine()); session.initialize(); session.send("보리차", "one"); session.remember("one")
        val old = session.state.value.data.memories.single(); session.correctMemory(old.id, "녹차")
        val d = session.state.value.data; val updated = d.memories.single()
        assertEquals(old.id, updated.supersedes); assertEquals("녹차", d.messages.single { it.id == updated.sourceMessageId }.text)
        assertTrue(MemoryRetrieval.search(d, "보리차").isEmpty()); assertEquals(updated, MemoryRetrieval.search(d, "녹차").single())
        assertTrue(session.correctMemory(updated.id, "물"))
        assertEquals(setOf(old.id, updated.id), session.state.value.data.memories.single().previousIds)
    }
    @Test fun correctableMemoryMatchesWhatTheSessionAccepts() = runTest {
        val session = ChatSession(Store(StoredData(consent = consent)), Engine())
        session.initialize(); session.send("보리차", "source"); session.remember("source")
        val original = session.state.value.data.memories.single()
        val data = session.state.value.data
        assertEquals(original, data.correctableMemory(original.id, "녹차"))
        for ((id, text) in listOf("unknown" to "녹차", original.id to "  ", original.id to "a".repeat(1001))) {
            assertEquals(null, data.correctableMemory(id, text))
            assertEquals(false, session.correctMemory(id, text))
        }
        assertEquals(null, data.copy(consent = data.consent.copy(memory = false)).correctableMemory(original.id, "녹차"))
        assertEquals(null, data.copy(ownerId = "other").correctableMemory(original.id, "녹차"))
        assertEquals(true, session.correctMemory(original.id, "녹차"))
        val updated = session.state.value.data.memories.single()
        assertEquals(setOf(original.id, updated.id), updated.lineageIds)
    }

    @Test fun memoryEditorContentOnlyReachesTheModelWhenRecallIsAllowed() = runTest {
        val engine = Engine()
        val session = ChatSession(Store(StoredData(consent = consent.copy(recall = false))), engine)
        session.initialize()
        session.send("보리차 선호", "source")
        session.remember("source")
        val original = session.state.value.data.memories.single()
        assertTrue(session.correctMemory(original.id, "나는 녹차를 좋아해"))
        session.send("녹차 기억나?", "recall-off")
        assertFalse(DialoguePrompt.build(engine.seen!!).contains("나는 녹차를 좋아해"))
        session.updateConsent(ConsentScope.RECALL, true)
        session.send("녹차 기억나?", "recall-on")
        assertEquals("나는 녹차를 좋아해", engine.seen!!.memories.single().text)
        assertFalse(engine.seen!!.messages.any { it.text == "나는 녹차를 좋아해" })
        assertTrue(DialoguePrompt.build(engine.seen!!).contains("나는 녹차를 좋아해"))
    }

    @Test fun legacyMemoryCorrectionIsRemovedFromChatAndDeletedWithItsMemory() = runTest {
        val corrected = Message("old-correction", 1, Role.USER, "합성 녹차 기록")
        val memory = Memory("correction", "local", corrected.id, corrected.text, supersedes = "old-memory")
        val store = Store(StoredData(consent = consent, messages = listOf(corrected), memories = listOf(memory), nextTurn = 2))
        val session = ChatSession(store, Engine())
        session.initialize()
        assertEquals(Role.MEMORY_SOURCE, session.state.value.data.messages.single().role)
        session.deleteMemory(memory.id)
        assertTrue(store.saved.messages.isEmpty())
        assertTrue(store.saved.memories.isEmpty())
    }

    @Test fun olderAuthorizedMemoryReachesPrivateContextOutsideTheRecentWindow() = runTest {
        val source = Message("old-tea-source", 1, Role.USER, "나는 보리차를 따뜻하게 마셔")
        val recent = (2L..60L).map { Message("later-$it", it, if (it <= 5) Role.USER else Role.MIRA,
            if (it <= 5) "보리차 합성 부가 설명 ".repeat(40) + "합성 사례 $it" else "합성 이전 대화 $it") }
        val memory = Memory("tea", "local", source.id, source.text, revision = 1)
        val longMemories = recent.take(4).map { Memory("long-${it.id}", "local", it.id, it.text, revision = it.turn) }
        val store = Store(StoredData(messages = listOf(source) + recent, memories = listOf(memory) + longMemories, consent = consent, nextTurn = 61))
        val engine = Engine(); val session = ChatSession(store, engine); session.initialize()
        session.send("보리차는? 기억나?", "recall-old")
        assertFalse(engine.seen!!.messages.any { it.id == source.id })
        assertTrue(engine.seen!!.memories.contains(memory))
        assertTrue(DialoguePrompt.build(engine.seen!!).contains(source.text))
    }
    @Test fun correctedMemoryAndWithdrawalReachTheNextPrivateContextAfterRestart() = runTest {
        val store = Store(StoredData(consent = consent)); val engine = Engine()
        val first = ChatSession(store, engine); first.initialize(); first.send("보리차를 좋아해", "source-for-recall"); first.remember("source-for-recall")
        val old = first.state.value.data.memories.single(); first.correctMemory(old.id, "녹차를 좋아해")
        val second = ChatSession(store, engine); second.initialize(); second.send("녹차는?", "new-recall")
        assertEquals(listOf("녹차를 좋아해"), engine.seen!!.memories.map { it.text })
        assertEquals(old.id, engine.seen!!.memories.single().supersedes)
        second.updateConsent(ConsentScope.RECALL, false); second.send("녹차는?", "recall-off")
        assertTrue(engine.seen!!.memories.isEmpty())
        second.updateConsent(ConsentScope.RECALL, true); second.deleteMemory(second.state.value.data.memories.single().id)
        second.send("녹차는?", "recall-deleted"); assertTrue(engine.seen!!.memories.isEmpty()); assertTrue(store.saved.memories.isEmpty())
    }
    @Test fun generatedResponseCannotBePromotedToMemory() = runTest {
        val session = ChatSession(Store(StoredData(consent = consent)), Engine()); session.initialize(); session.send("안녕", "one")
        session.remember(session.state.value.data.messages.last().id)
        assertEquals(Notice.INVALID_SOURCE, session.state.value.notice); assertTrue(session.state.value.data.memories.isEmpty())
    }
    @Test fun requestIdsSurviveRestartWithHistory() = runTest {
        val store = Store(StoredData(consent = consent)); val engine = Engine(); val first = ChatSession(store, engine); first.initialize(); first.send("안녕", "one")
        val restarted = ChatSession(store, engine); restarted.initialize(); restarted.send("다시", "one")
        assertEquals(1, engine.calls); assertEquals(Notice.DUPLICATE, restarted.state.value.notice)
    }
    @Test fun jealousyScenarioRecoversAndOriginalTextIsUnchanged() = runTest {
        val engine = Engine().apply { result = DialogueResult.Generated("어떤 점이 유용했어?", Provider.SCRIPTED_DEMO) }
        val store = Store(StoredData(consent = consent, stage = Stage.OBSESSION, intensity = 1)); val session = ChatSession(store, engine); session.initialize(); session.setDemo(true)
        session.send("다른 AI와 이야기했어", "one")
        val effect = session.state.value.effect!!; val original = session.state.value.data.messages.last().text
        assertEquals(Emotion.CALM, session.state.value.emotion)
        assertNotEquals(original, HorrorDirector.render(original, EffectPhase.DISTORT, 1))
        session.stopEffect(effect.envelope.id)
        assertNull(session.state.value.effect); assertEquals(Emotion.CALM, session.state.value.emotion)
        assertEquals(original, store.saved.messages.last().text)
    }
    @Test fun eventsNeverReplayAfterRestart() = runTest {
        val store = Store(StoredData(consent = consent, stage = Stage.OBSESSION, intensity = 1))
        val engine = Engine().apply { result = DialogueResult.Generated("합성 데모 응답", Provider.SCRIPTED_DEMO) }
        val s = ChatSession(store, engine); s.initialize(); s.setDemo(true); s.send("다른 AI와 이야기했어", "one")
        assertNotNull(s.state.value.effect); val restart = ChatSession(store, engine); restart.initialize()
        assertNull(restart.state.value.effect); assertEquals(2L, restart.state.value.data.nextEventSequence)
    }
    @Test fun cloudRemainsDisabledWithoutBothBuildAuthorizationAndConsent() = runTest {
        val p = Planner(); val s = ChatSession(Store(StoredData(consent = consent)), Engine(), p, false); s.initialize(); s.requestCloudStory(); assertEquals(0, p.calls)
        val s2 = ChatSession(Store(StoredData()), Engine(), p, true); s2.initialize(); s2.requestCloudStory(); assertEquals(0, p.calls)
    }
    @Test fun delayedCloudProposalIsRejectedAfterConsentWithdrawal() = runTest {
        val p = Planner().apply { gate = CompletableDeferred() }; val s = ChatSession(Store(StoredData(consent = consent, stage = Stage.OBSESSION, intensity = 1)), Engine(), p, true)
        s.initialize(); s.send("안녕", "one"); val job = launch { s.requestCloudStory() }; runCurrent(); s.setConsent(consent.copy(horror = false))
        p.gate!!.complete(StoryProposal(EventType.JEALOUS_GLITCH, 2100, 1)); job.join(); assertEquals(1, p.calls); assertNull(s.state.value.effect)
    }
    @Test fun cloudPlannerReceivesOnlyAbstractStateAndRateLimits() = runTest {
        val p = Planner(); val s = ChatSession(Store(StoredData(consent = consent, stage = Stage.OBSESSION, intensity = 1)), Engine(), p, true)
        s.initialize(); s.send("private-marker-987", "one"); s.requestCloudStory(); s.stopEffect(); s.requestCloudStory()
        assertEquals(1, p.calls); assertFalse(p.seen!!.toWire().contains("private-marker")); assertNotNull(s.state.value.data.messages.last())
    }
    @Test fun storageFailureFailsClosed() = runTest {
        val store = Store(); val engine = Engine(); val s = ChatSession(store, engine); s.initialize(); store.fails = true; s.send("개인 표식", "one")
        assertEquals(0, engine.calls); assertFalse(s.state.value.loaded); assertEquals(Notice.FAILED, s.state.value.notice)
    }
    @Test fun consentUpdatesUseLatestValueWhenAnotherSaveIsInFlight() = runTest {
        val store = Store(StoredData(consent = consent)); val s = ChatSession(store, Engine()); s.initialize()
        store.saveGate = CompletableDeferred()
        val recall = launch { s.updateConsent(ConsentScope.RECALL, false) }; runCurrent()
        val horror = launch { s.updateConsent(ConsentScope.HORROR, false) }; runCurrent()
        store.saveGate!!.complete(Unit); recall.join(); horror.join()
        assertFalse(s.state.value.data.consent.recall); assertFalse(s.state.value.data.consent.horror)
    }
    @Test fun cancelledDialogueCleansUpEvenWhenStorageHoldsMutex() = runTest {
        val store = Store(); val engine = Engine().apply { gate = CompletableDeferred() }; val s = ChatSession(store, engine); s.initialize()
        val request = launch { s.send("안녕", "one") }; runCurrent()
        store.saveGate = CompletableDeferred()
        val edit = launch { s.remember("missing") }; runCurrent(); request.cancel(); runCurrent()
        store.saveGate!!.complete(Unit); edit.join(); request.join()
        assertFalse(s.state.value.busy)
    }
    @Test fun cancelledCloudPlannerCleansUpEvenWhenStorageHoldsMutex() = runTest {
        val store = Store(StoredData(consent = consent, stage = Stage.OBSESSION, intensity = 1)); val p = Planner().apply { gate = CompletableDeferred() }; val engine = Engine()
        val s = ChatSession(store, engine, p, true); s.initialize()
        val request = launch { s.requestCloudStory() }; runCurrent(); store.saveGate = CompletableDeferred()
        val edit = launch { s.remember("missing") }; runCurrent(); request.cancel(); runCurrent()
        store.saveGate!!.complete(Unit); edit.join(); request.join(); s.send("안녕", "one")
        assertEquals(1, engine.calls)
    }
    @Test fun cancellingAfterInferenceWhileWaitingToAcceptResponseCleansUp() = runTest {
        val store = Store(); val engine = Engine().apply { gate = CompletableDeferred() }; val s = ChatSession(store, engine); s.initialize()
        val request = launch { s.send("안녕", "one") }; runCurrent(); store.saveGate = CompletableDeferred()
        val edit = launch { s.remember("missing") }; runCurrent()
        engine.gate!!.complete(engine.result); runCurrent(); request.cancel(); runCurrent()
        store.saveGate!!.complete(Unit); edit.join(); request.join()
        assertFalse(s.state.value.busy); assertEquals(1, s.state.value.data.messages.size)
    }
    @Test fun unreadableEncryptedStoreCanBeExplicitlyClearedWithoutDecrypting() = runTest {
        val store = Store(StoredData(messages = listOf(Message("private", 1, Role.USER, "synthetic")), consent = consent)).apply { loadFails = true }
        val s = ChatSession(store, Engine()); s.initialize(); assertFalse(s.state.value.loaded)
        s.clearConversation()
        assertTrue(store.saved.messages.isEmpty()); assertTrue(store.saved.memories.isEmpty()); assertTrue(s.state.value.loaded)
        assertEquals(Consent(), store.saved.consent)
    }
    @Test fun cancellationAfterResponseDiskWriteDoesNotRestoreReplyOnRestart() = runTest {
        var persisted = StoredData(consent = consent)
        val responseWritten = CompletableDeferred<Unit>()
        val store = object : LocalStore {
            override suspend fun load() = persisted
            override suspend fun save(data: StoredData) {
                persisted = data
                // A disk commit can finish before the caller resumes from withContext(IO).
                if (data.messages.any { it.role == Role.MIRA }) {
                    responseWritten.complete(Unit)
                    awaitCancellation()
                }
            }
        }
        val session = ChatSession(store, Engine()); session.initialize()
        val request = launch { session.send("합성 취소 검증", "cancel-after-write") }; runCurrent()
        assertTrue(responseWritten.isCompleted)
        request.cancelAndJoin()
        assertFalse(session.state.value.busy)
        assertEquals(Notice.CANCELLED, session.state.value.notice)
        val restarted = ChatSession(store, Engine()); restarted.initialize()
        assertEquals(listOf(Role.USER), restarted.state.value.data.messages.map { it.role })
        assertEquals("합성 취소 검증", restarted.state.value.data.messages.single().text)
    }
    @Test fun cancellationCleanupStorageFailureFailsClosed() = runTest {
        val store = Store(StoredData(consent = consent))
        val engine = Engine().apply { gate = CompletableDeferred() }
        val session = ChatSession(store, engine); session.initialize()
        val request = launch { session.send("합성 취소 검증", "cleanup-failure") }; runCurrent()
        store.fails = true
        request.cancelAndJoin()
        assertFalse(session.state.value.loaded)
        assertFalse(session.state.value.busy)
        assertEquals(Notice.FAILED, session.state.value.notice)
        session.send("추가 요청", "must-not-run")
        assertEquals(1, engine.calls)
        store.fails = false; session.clearConversation()
        assertTrue(session.state.value.loaded)
        assertTrue(store.saved.messages.isEmpty())
    }

    @Test fun emptyManualStoryDoesNotCallPlannerOrUseCooldown() = runTest {
        val planner = Planner()
        val session = ChatSession(Store(StoredData(consent = consent, stage = Stage.OBSESSION, intensity = 1)),
            Engine(), planner, true, now = { 1_000 })
        session.initialize()
        session.requestCloudStory()
        assertEquals(0, planner.calls)
        session.send("안녕", "one")
        session.requestCloudStory()
        assertEquals(1, planner.calls)
        assertNotNull(session.state.value.effect)
    }

    @Test fun manualPlanningPublishesBusyAndReleasesItAfterAValidatedScene() = runTest {
        val planner = Planner().apply { gate = CompletableDeferred() }
        val engine = Engine()
        val session = ChatSession(Store(StoredData(consent = consent, stage = Stage.OBSESSION, intensity = 1)), engine, planner, true)
        session.initialize()
        session.send("안녕", "first")
        val planning = launch { session.requestCloudStory() }
        runCurrent()
        assertTrue(session.state.value.busy)
        assertEquals(InteractionPhase.PLANNING, session.state.value.interactionPhase)
        var accepted = false
        session.send("보낼 초안", "draft") { accepted = true }
        assertFalse(accepted)
        assertEquals(Notice.BUSY, session.state.value.notice)
        assertEquals(1, engine.calls)
        assertFalse(session.state.value.data.messages.any { it.id == "draft" })
        planner.gate!!.complete(StoryProposal(EventType.JEALOUS_GLITCH, 2100, 1))
        planning.join()
        assertNotNull(session.state.value.effect)
        assertFalse(session.state.value.busy)
        assertEquals(InteractionPhase.IDLE, session.state.value.interactionPhase)
    }

    @Test fun draftIsAcknowledgedOnlyAfterItsUserMessageIsCommitted() = runTest {
        val store = Store(StoredData(consent = consent)).apply { saveGate = CompletableDeferred() }
        val engine = Engine().apply { gate = CompletableDeferred() }
        val session = ChatSession(store, engine)
        session.initialize()
        var accepted = false
        val sending = launch {
            session.send("보낼 초안", "draft") {
                assertEquals("draft", store.saved.messages.single().id)
                accepted = true
            }
        }
        runCurrent()
        assertFalse(accepted)
        store.saveGate!!.complete(Unit)
        runCurrent()
        assertTrue(accepted)
        assertTrue(sending.isActive)
        engine.gate!!.complete(engine.result)
        sending.join()
    }

}
