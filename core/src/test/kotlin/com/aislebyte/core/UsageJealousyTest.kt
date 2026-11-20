package com.aislebyte.core

import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlinx.coroutines.flow.toList
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class UsageJealousyTest {
    private val consent = Consent(history = true, horror = true, cloudStory = true, appUsage = true)
    private fun data() = StoredData(consent = consent, stage = Stage.OBSESSION, intensity = 1)
    private class Store(var data: StoredData) : LocalStore {
        var pauseAfterWrite = false
        var planningArmed = false
        var planningGate: CompletableDeferred<Unit>? = null
        var replyGate: CompletableDeferred<Unit>? = null
        val planningWritten = CompletableDeferred<Unit>()
        val written = CompletableDeferred<Unit>()
        override suspend fun load() = data
        override suspend fun save(data: StoredData) {
            this.data = data
            if (planningArmed) { planningArmed = false; planningWritten.complete(Unit); planningGate?.await() }
            if (replyGate != null && data.messages.any { it.role == Role.MIRA }) { written.complete(Unit); replyGate!!.await() }
            if (pauseAfterWrite && data.messages.any { it.role == Role.MIRA }) { pauseAfterWrite = false; written.complete(Unit); awaitCancellation() }
        }
    }
    private class Engine : PrivateDialogueEngine {
        val contexts = mutableListOf<DialogueContext>()
        var gate: CompletableDeferred<DialogueResult>? = null
        var provider = Provider.ON_DEVICE
        override suspend fun status() = Availability.AVAILABLE
        override suspend fun reply(context: DialogueContext): DialogueResult { contexts += context; return gate?.await() ?: DialogueResult.Generated("합성된 절제된 반응", provider) }
    }
    private class Planner : AbstractStoryPlanner {
        val contexts = mutableListOf<AbstractStoryContext>()
        override suspend fun propose(context: AbstractStoryContext): StoryProposal {
            contexts += context
            return StoryProposal(EventType.JEALOUS_GLITCH, 2400, 1)
        }
    }
    @Test fun usageUsesLocalRulesAndAddsNoFabricatedUserTurnEvenWhenCloudIsEnabled() = runTest {
        val store = Store(data()); val engine = Engine(); val planner = Planner()
        val session = ChatSession(store, engine, planner, true); session.initialize(); session.setUsageAccess(true)
        session.onAiUsage(AiUsageSignal("usage-1"))
        assertTrue(planner.contexts.isEmpty())
        assertEquals(Provider.ON_DEVICE, store.data.messages.single().provider)
        assertEquals(DialogueCue.APP_USAGE_REACTION, engine.contexts.single().cue)
        assertEquals(listOf(Role.MIRA), store.data.messages.map { it.role }); assertEquals(2L, store.data.nextTurn)
        assertEquals(EventTrigger.APP_USAGE, session.state.value.effect!!.envelope.trigger)
        assertEquals(StorySource.LOCAL_RULES, session.state.value.effect!!.envelope.source)
    }
    @Test fun stageAndBothUsagePermissionsAndHorrorAreRequired() = runTest {
        for (d in listOf(data().copy(stage = Stage.ASSISTANT), data().copy(stage = Stage.COMPANION), data().copy(consent = consent.copy(appUsage = false)), data().copy(consent = consent.copy(horror = false)), data().copy(intensity = 0))) {
            val engine = Engine(); val planner = Planner(); val session = ChatSession(Store(d), engine, planner, true)
            session.initialize(); session.setUsageAccess(true); session.onAiUsage(AiUsageSignal("blocked"))
            assertTrue(planner.contexts.isEmpty()); assertTrue(engine.contexts.isEmpty()); assertNull(session.state.value.effect)
        }
        val engine = Engine(); val session = ChatSession(Store(data()), engine, Planner(), true)
        session.initialize(); session.onAiUsage(AiUsageSignal("os-not-granted")); assertTrue(engine.contexts.isEmpty())
    }
    @Test fun realUsageWorksWithoutCloudBuildOrCloudConsent() = runTest {
        for ((cloudBuild, cloudConsent) in listOf(false to false, true to false, false to true)) {
            val planner = Planner(); val engine = Engine()
            val session = ChatSession(Store(data().copy(consent = consent.copy(cloudStory = cloudConsent))), engine, planner, cloudBuild)
            session.initialize(); session.setUsageAccess(true); session.onAiUsage(AiUsageSignal("no-cloud"))
            assertTrue(planner.contexts.isEmpty())
            assertEquals(DialogueCue.APP_USAGE_REACTION, engine.contexts.single().cue)
            assertEquals(StorySource.LOCAL_RULES, session.state.value.effect!!.envelope.source)
        }
    }
    @Test fun usageReactionPromptRemainsBoundedAndNamesNoObservedApp() {
        val context = DialogueContext(Stage.OBSESSION, Language.KO, emptyList(), emptyList(), false, DialogueCue.APP_USAGE_REACTION)
        for (budget in listOf(2048, 3072)) {
            val prompt = DialoguePrompt.build(context, budget)
            assertTrue(prompt.toByteArray(Charsets.UTF_8).size <= budget)
            assertTrue(prompt.contains("APP_USAGE_REACTION")); assertTrue(prompt.contains("No app names"))
            assertFalse(prompt.contains("com.openai.chatgpt")); assertFalse(prompt.contains("120000"))
        }
    }
    @Test fun usageConsentDoesNotImplicitlyEnableChatHistory() = runTest {
        val store = Store(data().copy(consent = consent.copy(history = false)))
        val session = ChatSession(store, Engine().apply { provider = Provider.SCRIPTED_DEMO })
        session.initialize(); session.setDemo(true); session.setUsageAccess(true); session.onAiUsage(AiUsageSignal("no-history"))
        assertEquals(1, session.state.value.data.messages.size); assertTrue(store.data.messages.isEmpty())
        assertFalse(session.state.value.data.consent.history)
    }
    @Test fun explicitDemoNeverCallsTheRealPlanner() = runTest {
        val planner = Planner(); val engine = Engine().apply { provider = Provider.SCRIPTED_DEMO }
        val session = ChatSession(Store(data()), engine, planner, true)
        session.initialize(); session.setDemo(true); session.setUsageAccess(true); session.onAiUsage(AiUsageSignal("demo-usage"))
        assertTrue(planner.contexts.isEmpty()); assertEquals(StorySource.SCRIPTED_DEMO, session.state.value.effect!!.envelope.source)
        assertEquals(DialogueCue.APP_USAGE_REACTION, engine.contexts.single().cue)
    }
    @Test fun appConsentWithdrawalDiscardsDelayedLocalReaction() = runTest {
        val planner = Planner()
        val engine = Engine().apply { gate = CompletableDeferred() }
        val store = Store(data())
        val session = ChatSession(store, engine, planner, true)
        session.initialize()
        session.setUsageAccess(true)
        val job = launch { session.onAiUsage(AiUsageSignal("withdraw")) }
        runCurrent()
        assertEquals(DialogueCue.APP_USAGE_REACTION, engine.contexts.single().cue)
        session.updateConsent(ConsentScope.APP_USAGE, false)
        engine.gate!!.complete(DialogueResult.Generated("합성 지연 반응", Provider.ON_DEVICE))
        job.join()
        assertTrue(planner.contexts.isEmpty())
        assertTrue(store.data.messages.isEmpty())
        assertFalse(session.state.value.busy)
        assertNull(session.state.value.effect)
    }
    @Test fun unobservedOsWithdrawalDuringReactionCannotCommitAndReleasesBusy() = runTest {
        var granted = true; val engine = Engine().apply { gate = CompletableDeferred() }; val store = Store(data())
        val session = ChatSession(store, engine, Planner(), true, usageAccessCheck = { granted })
        session.initialize(); session.setUsageAccess(true)
        val job = launch { session.onAiUsage(AiUsageSignal("revoke-os")) }; runCurrent(); assertEquals(1, engine.contexts.size)
        granted = false; engine.gate!!.complete(DialogueResult.Generated("합성 지연 반응", Provider.ON_DEVICE)); job.join()
        assertTrue(store.data.messages.isEmpty()); assertNull(session.state.value.effect); assertFalse(session.state.value.busy)
    }
    @Test fun stageChangeDuringUsageEventDiscardsTheReaction() = runTest {
        val engine = Engine().apply { gate = CompletableDeferred() }; val session = ChatSession(Store(data()), engine, Planner(), true)
        session.initialize(); session.setUsageAccess(true)
        val job = launch { session.onAiUsage(AiUsageSignal("stage-change")) }; runCurrent()
        session.setStage(Stage.COMPANION); engine.gate!!.complete(DialogueResult.Generated("합성 지연 반응", Provider.ON_DEVICE)); job.join()
        assertTrue(session.state.value.data.messages.isEmpty()); assertNull(session.state.value.effect)
    }
    @Test fun duplicateUsageSignalCannotReplayAfterCooldown() = runTest {
        var time = 100_000L; val engine = Engine(); val session = ChatSession(Store(data()), engine, Planner(), true, now = { time })
        session.initialize(); session.setUsageAccess(true); session.onAiUsage(AiUsageSignal("same")); session.stopEffect()
        time += 60_001; session.onAiUsage(AiUsageSignal("same")); assertEquals(1, engine.contexts.size)
        session.onAiUsage(AiUsageSignal("fresh")); assertEquals(2, engine.contexts.size); assertEquals(3L, session.state.value.data.nextEventSequence)
    }
    @Test fun unavailableLocalReactionLeavesNoSceneAndNeverFallsBackToCloud() = runTest {
        val planner = Planner()
        val engine = Engine().apply {
            gate = CompletableDeferred(DialogueResult.Unavailable(Availability.UNAVAILABLE))
        }
        val session = ChatSession(Store(data()), engine, planner, true)
        session.initialize()
        session.setUsageAccess(true)
        session.onAiUsage(AiUsageSignal("local-unavailable"))
        assertTrue(planner.contexts.isEmpty())
        assertEquals(DialogueCue.APP_USAGE_REACTION, engine.contexts.single().cue)
        assertNull(session.state.value.effect)
        assertFalse(session.state.value.busy)
    }
    @Test fun eventValidatorAlsoRequiresUsagePermissions() {
        val event = EventEnvelope("event", StoryProposal(EventType.JEALOUS_GLITCH, 2400, 1), Revision(), 1,
            source = StorySource.LOCAL_RULES, trigger = EventTrigger.APP_USAGE)
        val state = ChatState(data = data(), loaded = true, usageAccess = true)
        assertTrue(HorrorEventValidator().validate(event, state, emptySet(), null, 1))
        assertFalse(HorrorEventValidator().validate(event.copy(source = StorySource.CLOUD), state, emptySet(), null, 1))
        assertFalse(HorrorEventValidator().validate(event, state.copy(usageAccess = false), emptySet(), null, 1))
        assertFalse(HorrorEventValidator().validate(event, state.copy(data = data().copy(consent = consent.copy(appUsage = false))), emptySet(), null, 1))
    }
    @Test fun cancellationAfterUsageReplyWriteRestoresAcceptedDiskSnapshot() = runTest {
        val store = Store(data()).apply { pauseAfterWrite = true }; val session = ChatSession(store, Engine(), Planner(), true)
        session.initialize(); session.setUsageAccess(true)
        val job = launch { session.onAiUsage(AiUsageSignal("cancel-write")) }; runCurrent()
        assertTrue(store.written.isCompleted); job.cancelAndJoin()
        assertTrue(store.data.messages.isEmpty()); assertEquals(1L, store.data.nextEventSequence); assertNull(session.state.value.effect)
    }
    @Test fun osWithdrawalWhilePreparingDiskWritePreventsLocalReaction() = runTest {
        var granted = true; val store = Store(data()); val planner = Planner(); val engine = Engine()
        val session = ChatSession(store, engine, planner, true, usageAccessCheck = { granted })
        session.initialize(); session.setUsageAccess(true)
        store.planningGate = CompletableDeferred(); store.planningArmed = true
        val job = launch { session.onAiUsage(AiUsageSignal("prepare-revoked")) }; runCurrent()
        assertTrue(store.planningWritten.isCompleted); granted = false; store.planningGate!!.complete(Unit); job.join()
        assertTrue(planner.contexts.isEmpty()); assertTrue(engine.contexts.isEmpty()); assertFalse(session.state.value.busy)
    }
    @Test fun osWithdrawalDuringFinalDiskWriteRollsBackWithoutPublishingAReaction() = runTest {
        var granted = true; val store = Store(data()).apply { replyGate = CompletableDeferred() }
        val session = ChatSession(store, Engine(), Planner(), true, usageAccessCheck = { granted })
        session.initialize(); session.setUsageAccess(true)
        val seen = mutableListOf<ChatState>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { session.state.toList(seen) }
        val job = launch { session.onAiUsage(AiUsageSignal("final-write-revoked")) }; runCurrent()
        assertTrue(store.written.isCompleted); granted = false; store.replyGate!!.complete(Unit); job.join()
        assertTrue(store.data.messages.isEmpty()); assertEquals(1L, store.data.nextEventSequence)
        assertFalse(session.state.value.busy); assertNull(session.state.value.effect)
        assertTrue(seen.none { it.effect != null || it.data.messages.any { m -> m.role == Role.MIRA } })
    }
}
