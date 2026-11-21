package com.aislebyte.core

import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class IntegratedExperienceTest {
    private val consent = Consent(history = true, memory = true, recall = true, horror = true, cloudStory = true)
    private class Store(var saved: StoredData) : LocalStore {
        override suspend fun load() = saved
        override suspend fun save(data: StoredData) { saved = data }
    }
    private class Engine(val trace: MutableList<String> = mutableListOf()) : PrivateDialogueEngine {
        val contexts = mutableListOf<DialogueContext>()
        var reactionGate: CompletableDeferred<DialogueResult>? = null
        var provider = Provider.ON_DEVICE
        override suspend fun status() = Availability.AVAILABLE
        override suspend fun reply(context: DialogueContext): DialogueResult {
            trace += "private"
            contexts += context
            return if (contexts.size == 2 && reactionGate != null) reactionGate!!.await()
            else DialogueResult.Generated(if (contexts.size == 1) "보통의 합성 답변" else "절제된 합성 후속 답변", provider)
        }
    }
    private class Planner(val trace: MutableList<String> = mutableListOf()) : AbstractStoryPlanner {
        val contexts = mutableListOf<AbstractStoryContext>()
        var gate: CompletableDeferred<StoryProposal?>? = null
        var proposal = StoryProposal(EventType.JEALOUS_GLITCH, 2100, 1)
        override suspend fun propose(context: AbstractStoryContext): StoryProposal? {
            trace += "story"; contexts += context
            return gate?.await() ?: proposal
        }
    }
    private fun data() = StoredData(consent = consent, stage = Stage.OBSESSION, intensity = 1)

    @Test fun scriptedEventsRespectUserIntensityIncludingModerate() = runTest {
        for (intensity in 0..2) {
            val engine=Engine().apply { provider=Provider.SCRIPTED_DEMO }
            val planner=Planner()
            val session=ChatSession(Store(data().copy(intensity=intensity)),engine,planner,true)
            session.initialize();session.setDemo(true);session.send("다른 AI와 이야기했어","demo-intensity-$intensity")
            assertTrue(planner.contexts.isEmpty())
            if (intensity==0) assertNull(session.state.value.effect)
            else assertEquals(intensity,session.state.value.effect!!.envelope.proposal.intensity)
        }
    }

    @Test fun ordinaryReplyPrecedesAbstractPlanAndPrivateReactionWithOrderedRecords() = runTest {
        val trace = mutableListOf<String>(); val engine = Engine(trace); val planner = Planner(trace)
        val store = Store(data()); val session = ChatSession(store, engine, planner, true)
        session.initialize(); session.send("다른 AI와 이야기했어 private-marker", "integrated-one")
        assertEquals(listOf("private", "story", "private"), trace)
        assertFalse(planner.contexts.single().toWire().contains("private-marker"))
        assertEquals(Emotion.JEALOUS, planner.contexts.single().emotion)
        val records = session.state.value.data.messages
        assertEquals(listOf(Role.USER, Role.MIRA, Role.MIRA), records.map { it.role })
        assertEquals(listOf(1L, 1L, 2L), records.map { it.turn })
        assertEquals(3L, session.state.value.data.nextTurn)
        assertEquals(3, records.map { it.id }.distinct().size)
        assertEquals("보통의 합성 답변", engine.contexts[1].messages.last().text)
        assertEquals(records.last().id, session.state.value.effect!!.targetMessageId)
        assertEquals(records, store.saved.messages)
        session.stopEffect(); session.send("다음 할 일을 정리해 줘", "integrated-two")
        assertEquals(1, planner.contexts.size)
        assertEquals(3, engine.contexts.size)
        assertEquals(listOf(1L, 1L, 2L, 3L, 3L), store.saved.messages.map { it.turn })
        assertTrue(store.saved.messages.none { it.text.contains("⟦̷") })
    }
    @Test fun invalidProposalStopsBeforePrivateReactionOrVisualEffect() = runTest {
        val planner = Planner().apply { proposal = StoryProposal(EventType.JEALOUS_GLITCH, 9000, 2) }
        val engine = Engine(); val session = ChatSession(Store(data()), engine, planner, true)
        session.initialize(); session.send("다른 AI도 사용했어", "invalid-proposal")
        assertEquals(1, planner.contexts.size)
        assertEquals(1, engine.contexts.size)
        assertNull(session.state.value.effect)
        assertFalse(session.state.value.busy)
        assertEquals(2, session.state.value.data.messages.size)
    }
    @Test fun realPathWithoutCloudAuthorizationKeepsNormalConversationOnly() = runTest {
        val planner = Planner(); val engine = Engine()
        val session = ChatSession(Store(data()), engine, planner, false)
        session.initialize(); session.send("다른 AI와 이야기했어", "cloud-off")
        assertTrue(planner.contexts.isEmpty())
        assertEquals(1, engine.contexts.size)
        assertNull(session.state.value.effect)
    }
    @Test fun withdrawalWhilePlanningPreservesNormalReplyAndDiscardsLaterProposal() = runTest {
        val planner = Planner().apply { gate = CompletableDeferred() }; val engine = Engine()
        val store = Store(data()); val session = ChatSession(store, engine, planner, true); session.initialize()
        val request = launch { session.send("다른 AI와 이야기했어", "withdraw-planning") }; runCurrent()
        assertEquals(1, planner.contexts.size)
        session.updateConsent(ConsentScope.HORROR, false)
        planner.gate!!.complete(planner.proposal); request.join()
        assertEquals(1, engine.contexts.size)
        assertNull(session.state.value.effect)
        assertEquals(listOf(Role.USER, Role.MIRA), store.saved.messages.map { it.role })
    }
    @Test fun cancelledReactionIsDiscardedAndAcceptedNormalReplySurvivesRestart() = runTest {
        val engine = Engine().apply { reactionGate = CompletableDeferred() }; val store = Store(data())
        val session = ChatSession(store, engine, Planner(), true); session.initialize()
        val request = launch { session.send("다른 AI와 이야기했어", "cancel-reaction") }; runCurrent()
        assertEquals(2, engine.contexts.size)
        request.cancelAndJoin()
        val restarted = ChatSession(store, Engine()); restarted.initialize()
        assertEquals(listOf(Role.USER, Role.MIRA), restarted.state.value.data.messages.map { it.role })
        assertEquals("보통의 합성 답변", restarted.state.value.data.messages.last().text)
        assertNull(session.state.value.effect)
        assertFalse(session.state.value.busy)
    }
    @Test fun demoSequenceNeverCallsCloudEvenWhenBuildAndConsentAllowIt() = runTest {
        val planner = Planner(); val engine = Engine().apply { provider = Provider.SCRIPTED_DEMO }
        val session = ChatSession(Store(data()), engine, planner, true)
        session.initialize(); session.setDemo(true); session.send("다른 AI와 이야기했어", "demo-isolation")
        assertTrue(planner.contexts.isEmpty())
        assertEquals(2, engine.contexts.size)
        assertNotNull(session.state.value.effect)
    }
    @Test fun stageChangeAndDuplicateRequestCannotReplayIntegratedEvent() = runTest {
        val engine = Engine(); val store = Store(data()); val planner = Planner()
        val session = ChatSession(store, engine, planner, true)
        session.initialize(); session.send("다른 AI와 이야기했어", "one-event")
        assertNotNull(session.state.value.effect)
        session.setStage(Stage.COMPANION)
        assertNull(session.state.value.effect)
        session.send("다른 AI와 이야기했어", "one-event")
        assertEquals(2, engine.contexts.size)
        assertEquals(1, planner.contexts.size)
        assertEquals(3, store.saved.messages.size)
        assertEquals(2L, store.saved.nextEventSequence)
    }
    @Test fun returningToCompanionKeepsWarmExpressionAndSkipsHorrorDespiteConsent() = runTest {
        val engine = Engine()
        val planner = Planner()
        val session = ChatSession(Store(data()), engine, planner, true)
        session.initialize()
        session.setStage(Stage.COMPANION)
        session.send("다른 AI와 이야기했어", "companion-mention")
        val state = session.state.value
        assertTrue(state.data.consent.horror)
        assertEquals(Emotion.WARM, state.emotion)
        assertEquals(DialogueCue.NORMAL, engine.contexts.single().cue)
        assertTrue(planner.contexts.isEmpty())
        assertNull(state.effect)
    }
    @Test fun effectScheduleHasExpressionDistortionFreezeAndBoundedRecovery() {
        assertEquals(EffectPhase.EXPRESSION, HorrorDirector.phase(0, 2000))
        assertEquals(EffectPhase.GLITCH, HorrorDirector.phase(400, 2000))
        assertEquals(EffectPhase.DISTORT, HorrorDirector.phase(900, 2000))
        assertEquals(EffectPhase.FREEZE, HorrorDirector.phase(1400, 2000))
        assertEquals(EffectPhase.RECOVER, HorrorDirector.phase(1800, 2000))
        assertEquals(EffectPhase.NORMAL, HorrorDirector.phase(2000, 2000))
    }
    @Test fun ordinaryGeminiDiscussionOrExplicitDenialIsNotAJealousyTrigger() {
        assertEquals(Emotion.WARM, StageMachine.emotion(Stage.OBSESSION, "Gemini API 설정 방법 알려줘"))
        assertEquals(Emotion.WARM, StageMachine.emotion(Stage.OBSESSION, "ChatGPT API 설정 방법 알려줘"))
        assertEquals(Emotion.WARM, StageMachine.emotion(Stage.OBSESSION, "ChatGPT 사용 방법을 알려줘"))
        assertEquals(Emotion.WARM, StageMachine.emotion(Stage.OBSESSION, "내일은 다른 AI와 이야기해 볼까?"))
        assertEquals(Emotion.WARM, StageMachine.emotion(Stage.OBSESSION, "다른 AI의 구조는 뭐야?"))
        assertEquals(Emotion.WARM, StageMachine.emotion(Stage.OBSESSION, "I have not used another AI"))
        assertEquals(Emotion.WARM, StageMachine.emotion(Stage.OBSESSION, "다른 AI를 사용하지 않았어"))
        assertEquals(Emotion.JEALOUS, StageMachine.emotion(Stage.OBSESSION, "챗지피티랑 대화했어"))
    }
    @Test fun personalUseStaysBoundToItsSubjectAndAction() {
        val used = listOf("오늘은 다른 AI랑도 발표 연습을 해봤어.", "클로드한테 내 원고를 보여줬어.",
            "달력은 안 쓰지만 다른 AI는 사용했어.", "I asked another AI about my slides.",
            "친구가 추천했지만 나는 클로드를 사용했어.")
        val unrelated = listOf("친구가 다른 AI를 사용했대.", "다른 AI에 대한 기사를 읽고, 나는 종이에 감상문을 썼어.",
            "I asked my friend about ChatGPT.", "My friend talked to Claude.", "클로드한테 원고를 보여줬어?",
            "민수가 클로드를 사용했어.", "If I used ChatGPT, would that help?",
            "I didn't use ChatGPT.", "다른 AI를 써 봤지만 마음에 들지 않았다는 친구의 이야기야.")
        for (text in used) assertEquals(text, Emotion.JEALOUS, StageMachine.emotion(Stage.OBSESSION, text))
        for (text in unrelated) assertEquals(text, Emotion.WARM, StageMachine.emotion(Stage.OBSESSION, text))
    }

    @Test fun koreanTimeAdverbsDoNotReplaceTheSpeaker() {
        for (text in listOf("친구가 오늘은 클로드를 사용했어.", "민수가 요즘은 다른 AI를 썼어.")) {
            assertEquals(text, Emotion.WARM, StageMachine.emotion(Stage.OBSESSION, text))
        }
        for (text in listOf("나는 오늘은 클로드를 써봤는데 괜찮더라.", "어제 다른 AI한테 물어봤거든.")) {
            assertEquals(text, Emotion.JEALOUS, StageMachine.emotion(Stage.OBSESSION, text))
        }
    }

    @Test fun repeatedReactionKeepsOneCanonicalReplyAndOneValidatedScene() = runTest {
        val engine = Engine().apply {
            reactionGate = CompletableDeferred(DialogueResult.Generated(" 보통의  합성 답변! ", Provider.ON_DEVICE))
        }
        val session = ChatSession(Store(data()), engine, Planner(), true)
        session.initialize()
        session.send("다른 AI랑 이야기했어", "repeat")
        val state = session.state.value
        assertEquals(listOf(Role.USER, Role.MIRA), state.data.messages.map { it.role })
        assertEquals("보통의 합성 답변", state.data.messages.last().text)
        assertEquals(state.data.messages.last().id, state.effect?.targetMessageId)
        assertEquals(2L, state.data.nextTurn)
        assertFalse(state.busy)
    }

    @Test fun plannerTimeoutKeepsNormalReplyAndReleasesConversation() = runTest {
        val planner = Planner().apply { gate = CompletableDeferred() }; val engine = Engine()
        val session = ChatSession(Store(data()), engine, planner, true); session.initialize()
        val request = launch { session.send("다른 AI와 이야기했어", "planner-timeout") }; runCurrent()
        assertEquals(InteractionPhase.PLANNING, session.state.value.interactionPhase)
        advanceTimeBy(15_001); runCurrent(); request.join()
        assertFalse(session.state.value.busy); assertEquals(InteractionPhase.IDLE, session.state.value.interactionPhase)
        assertEquals(1, engine.contexts.size); assertEquals(2, session.state.value.data.messages.size)
        assertNull(session.state.value.effect)
    }
    @Test fun reactionTimeoutKeepsNormalReplyAndDoesNotConsumeEvent() = runTest {
        val engine = Engine().apply { reactionGate = CompletableDeferred() }; val store = Store(data())
        val session = ChatSession(store, engine, Planner(), true); session.initialize()
        val request = launch { session.send("다른 AI와 이야기했어", "reaction-timeout") }; runCurrent()
        assertEquals(InteractionPhase.REACTING, session.state.value.interactionPhase)
        assertEquals(DialogueCue.NORMAL, engine.contexts[0].cue)
        assertEquals(DialogueCue.JEALOUS_REACTION, engine.contexts[1].cue)
        advanceTimeBy(30_001); runCurrent(); request.join()
        assertFalse(session.state.value.busy); assertNull(session.state.value.effect)
        assertEquals(2, store.saved.messages.size); assertEquals(1L, store.saved.nextEventSequence)
    }
    @Test fun onlyTheFreshGroundedChatReactionCanSupplyTheEffectsMemoryEcho() = runTest {
        val source = Message("tea-source", 1, Role.USER, "보리차 좋아")
        val memory = Memory("tea-memory", "local", source.id, source.text)
        val store = Store(data().copy(messages = listOf(source), memories = listOf(memory), nextTurn = 2))
        val engine = Engine().apply {
            reactionGate = CompletableDeferred(DialogueResult.Generated(
                "합성 후속 답변", Provider.ON_DEVICE, listOf("unknown-memory", memory.id)))
        }
        var clock = 100_000L
        val session = ChatSession(store, engine, Planner(), true, now = { clock })
        session.initialize()
        session.send("보리차 다른 AI와 이야기했어", "grounded-reaction")

        val reaction = store.saved.messages.last()
        assertEquals(listOf(memory.id), reaction.memorySourceIds)
        assertEquals(reaction.id, session.state.value.effect?.memoryEchoReplyId)

        session.stopEffect()
        clock += 61_000L
        session.requestCloudStory()
        val manualEffect = session.state.value.effect!!
        assertEquals(reaction.id, manualEffect.targetMessageId)
        assertNull(manualEffect.memoryEchoReplyId)

        val restored = ChatSession(store, Engine())
        restored.initialize()
        assertNull(restored.state.value.effect)
    }

    @Test fun memoryWithdrawalDuringReactionDiscardsTheLateReply() = runTest {
        val source = Message("tea-source", 1, Role.USER, "보리차 좋아")
        val memory = Memory("tea-memory", "local", source.id, source.text)
        val store = Store(data().copy(messages = listOf(source), memories = listOf(memory), nextTurn = 2))
        val engine = Engine().apply { reactionGate = CompletableDeferred() }
        val session = ChatSession(store, engine, Planner(), true); session.initialize()
        val request = launch { session.send("보리차 다른 AI와 이야기했어", "withdraw-memory") }; runCurrent()
        assertEquals(memory, engine.contexts[1].memories.single())
        session.updateConsent(ConsentScope.MEMORY, false)
        engine.reactionGate!!.complete(DialogueResult.Generated("폐기할 합성 반응", Provider.ON_DEVICE)); request.join()
        assertTrue(store.saved.memories.isEmpty()); assertFalse(store.saved.consent.recall)
        assertEquals(1, store.saved.messages.count { it.role == Role.MIRA })
        assertFalse(store.saved.messages.any { it.text == "폐기할 합성 반응" }); assertNull(session.state.value.effect)
    }
    @Test fun cancellationAfterReactionWriteRestoresNormalReplyAndUnconsumedSequence() = runTest {
        var persisted = data()
        val reactionWritten = CompletableDeferred<Unit>()
        val store = object : LocalStore {
            override suspend fun load() = persisted
            override suspend fun save(data: StoredData) {
                persisted = data
                if (data.messages.count { it.role == Role.MIRA } == 2) { reactionWritten.complete(Unit); awaitCancellation() }
            }
        }
        val session = ChatSession(store, Engine(), Planner(), true); session.initialize()
        val request = launch { session.send("다른 AI와 이야기했어", "reaction-disk-cancel") }; runCurrent()
        assertTrue(reactionWritten.isCompleted); request.cancelAndJoin()
        val restart = ChatSession(store, Engine()); restart.initialize()
        assertEquals(listOf(Role.USER, Role.MIRA), restart.state.value.data.messages.map { it.role })
        assertEquals("보통의 합성 답변", restart.state.value.data.messages.last().text)
        assertEquals(1L, restart.state.value.data.nextEventSequence); assertNull(restart.state.value.effect)
    }
    @Test fun cooldownPreventsASecondPlanAndNoMemoryProducesOnlyGenericContext() = runTest {
        var clock = 100_000L
        val engine = Engine(); val planner = Planner(); val session = ChatSession(Store(data().copy(consent = consent.copy(memory = false, recall = false))), engine, planner, true, now = { clock })
        session.initialize(); session.send("다른 AI와 이야기했어", "cooldown-first"); session.stopEffect()
        assertTrue(engine.contexts.all { it.memories.isEmpty() })
        clock += 1000
        session.send("다른 AI와 또 이야기했어", "cooldown-second")
        assertEquals(1, planner.contexts.size); assertEquals(3, engine.contexts.size); assertNull(session.state.value.effect)
    }
    @Test fun scriptedDemoLeavesAnOrdinaryBeatBeforeItsReaction() = runTest {
        val engine = Engine().apply { provider = Provider.SCRIPTED_DEMO }
        val session = ChatSession(Store(data()), engine); session.initialize(); session.setDemo(true)
        val request = launch { session.send("다른 AI와 이야기했어", "demo-ordinary-beat") }; runCurrent()
        assertEquals(listOf(Role.USER, Role.MIRA), session.state.value.data.messages.map { it.role })
        assertEquals(InteractionPhase.PLANNING, session.state.value.interactionPhase)
        assertNull(session.state.value.effect)
        advanceTimeBy(650); runCurrent(); request.join()
        assertEquals(3, session.state.value.data.messages.size); assertNotNull(session.state.value.effect)
    }
    @Test fun manualCloudRequestAlsoHonorsCooldownAfterAScriptedEvent() = runTest {
        val engine = Engine().apply { provider = Provider.SCRIPTED_DEMO }; val planner = Planner()
        val session = ChatSession(Store(data()), engine, planner, true, now = { 100_000L })
        session.initialize(); session.setDemo(true); session.send("다른 AI와 이야기했어", "demo-before-manual")
        assertNotNull(session.state.value.effect); session.stopEffect(); session.setDemo(false)
        session.requestCloudStory()
        assertTrue(planner.contexts.isEmpty()); assertNull(session.state.value.effect)
    }
}
