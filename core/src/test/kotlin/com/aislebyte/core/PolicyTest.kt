package com.aislebyte.core

import org.junit.Assert.*
import org.junit.Test

class PolicyTest {
    private val consent = Consent(history = true, memory = true, recall = true, horror = true)
    private val source = Message("source", 1, Role.USER, "나는 보리차를 좋아해")
    private val memory = Memory("mem", "local", "source", source.text)
    private val data = StoredData(messages = listOf(source), memories = listOf(memory), consent = consent, stage = Stage.OBSESSION, intensity = 2)
    private val event = EventEnvelope("evt", StoryProposal(EventType.JEALOUS_GLITCH, 2100, 1), data.revision, 1)
    @Test fun retrievesAuthorizedUserSource() { assertEquals(listOf(memory), MemoryRetrieval.search(data, "보리차")) }
    @Test fun retrievalDoesNotReuseUiPageLimit() {
        val many = (1..60).map { memory.copy(id = "m$it", text = if (it == 1) "보리차" else "다른 기억 $it", sourceMessageId = "s$it") }
        val sources = many.mapIndexed { i, m -> Message(m.sourceMessageId, i.toLong(), Role.USER, m.text) }
        assertEquals("m1", MemoryRetrieval.search(data.copy(memories = many, messages = sources), "보리차").single().id)
    }
    @Test fun deniesOtherOwner() { assertTrue(MemoryRetrieval.search(data.copy(memories = listOf(memory.copy(ownerId = "other"))), "보리차").isEmpty()) }
    @Test fun deniesMissingOrMismatchedSource() {
        assertTrue(MemoryRetrieval.search(data.copy(messages = emptyList()), "보리차").isEmpty())
        assertTrue(MemoryRetrieval.search(data.copy(memories = listOf(memory.copy(text = "보리차를 싫어해"))), "보리차").isEmpty())
    }
    @Test fun generatedTextIsNotMemoryEvidence() {
        assertTrue(MemoryRetrieval.search(data.copy(messages = listOf(source.copy(role = Role.MIRA))), "보리차").isEmpty())
        assertTrue(MemoryRetrieval.search(data.copy(memories = listOf(memory.copy(evidence = Evidence.AI_INFERENCE))), "보리차").isEmpty())
    }
    @Test fun recallConsentIsIndependent() { assertTrue(MemoryRetrieval.search(data.copy(consent = consent.copy(recall = false)), "보리차").isEmpty()) }
    @Test fun stageTransitionRequiresProgressionButAllowsRetreat() {
        assertTrue(StageMachine.allows(Stage.ASSISTANT, Stage.COMPANION))
        assertTrue(StageMachine.allows(Stage.COMPANION, Stage.OBSESSION))
        assertFalse(StageMachine.allows(Stage.ASSISTANT, Stage.OBSESSION))
        assertTrue(StageMachine.allows(Stage.OBSESSION, Stage.ASSISTANT))
    }
    @Test fun conversationKeepsItsOrdinaryToneInGlitchMode() {
        assertEquals(Emotion.CALM, StageMachine.conversationEmotion(Stage.ASSISTANT))
        assertEquals(Emotion.WARM, StageMachine.conversationEmotion(Stage.COMPANION))
        assertEquals(Emotion.WARM, StageMachine.conversationEmotion(Stage.OBSESSION))
    }
    @Test fun cloudPayloadHasOnlyAbstractFields() {
        val context = AbstractStoryContext(Stage.OBSESSION, Emotion.JEALOUS, 2, 17)
        assertEquals("{\"mode\":\"GLITCH\",\"intensity\":2}", context.toCloudWire())
        assertEquals(context.toCloudWire(), context.copy(emotion = Emotion.WARM).toCloudWire())
        assertEquals(event.proposal, StrictStoryParser.parse("""{"type":"DISPLAY_GLITCH","durationMs":2100,"intensity":1}"""))
        assertThrows(IllegalArgumentException::class.java) { context.copy(trigger = EventTrigger.APP_USAGE).toCloudWire() }
        assertEquals(setOf("stage", "emotion", "intensity", "sequence", "director", "trigger"),
            AbstractStoryContext::class.java.declaredFields.filter { !it.isSynthetic }.map { it.name }.toSet())
        assertTrue(DirectorContext::class.java.declaredFields.none { it.type == String::class.java })
    }
    @Test fun parserAcceptsAnyKeyOrder() {
        assertEquals(event.proposal, StrictStoryParser.parse("{\"intensity\":1,\"type\":\"JEALOUS_GLITCH\",\"durationMs\":2100}"))
    }
    @Test fun rejectsUnknownDuplicateExtraAndNestedJson() {
        listOf(
            "{\"type\":\"COMMAND\",\"durationMs\":2100,\"intensity\":1}",
            "{\"type\":\"JEALOUS_GLITCH\",\"type\":\"JEALOUS_GLITCH\",\"durationMs\":2100,\"intensity\":1}",
            "{\"type\":\"JEALOUS_GLITCH\",\"durationMs\":2100,\"intensity\":1,\"approved\":true}",
            "{\"type\":{\"exec\":\"x\"},\"durationMs\":2100,\"intensity\":1}",
            "{\"type\":\"JEALOUS_GLITCH\",\"durationMs\":1e9,\"intensity\":1}",
            "{\"type\":\"JEALOUS_GLITCH\",\"durationMs\":2100,\"intensity\":1,}",
        ).forEach { assertNull(it, StrictStoryParser.parse(it)) }
    }
    @Test fun acceptsCurrentBoundedEvent() { assertTrue(HorrorEventValidator().validate(event, ChatState(data = data), emptySet(), null, 100)) }
    @Test fun rejectsStaleStageConsentSequenceAndDuplicates() {
        val validator = HorrorEventValidator(); val state = ChatState(data = data)
        assertFalse(validator.validate(event.copy(revision = Revision(memory = 1)), state, emptySet(), null, 100))
        assertFalse(validator.validate(event, state.copy(data = data.copy(stage = Stage.ASSISTANT)), emptySet(), null, 100))
        assertFalse(validator.validate(event, state.copy(data = data.copy(consent = consent.copy(horror = false))), emptySet(), null, 100))
        assertFalse(validator.validate(event.copy(sequence = 2), state, emptySet(), null, 100))
        assertFalse(validator.validate(event, state, setOf("evt"), null, 100))
    }
    @Test fun rejectsCooldownActiveEffectAndOutOfBounds() {
        val validator = HorrorEventValidator()
        assertFalse(validator.validate(event, ChatState(data = data), emptySet(), 100, 101))
        assertFalse(validator.validate(event, ChatState(data = data, effect = ActiveEffect(event, "msg")), emptySet(), null, 100))
        assertFalse(validator.validate(event.copy(proposal = event.proposal.copy(durationMs = 99_999)), ChatState(data = data), emptySet(), null, 100))
        assertFalse(validator.validate(event.copy(proposal = event.proposal.copy(intensity = 3)), ChatState(data = data), emptySet(), null, 100))
    }
    @Test fun temporaryDisplayChangesRecoverWithoutMutatingRecord() {
        val original = "안녕 👩‍🚀 MIRA e\u0301"; val stored = Message("x", 1, Role.MIRA, original)
        assertNotEquals(original, HorrorDirector.render(original, EffectPhase.DISTORT, 2))
        assertEquals(original, stored.text)
        assertEquals(original, HorrorDirector.render(original, EffectPhase.NORMAL, 2))
        assertEquals(EffectPhase.EXPRESSION, HorrorDirector.phase(0, 2100))
        assertEquals(EffectPhase.DISTORT, HorrorDirector.phase(800, 2100))
        assertEquals(EffectPhase.FREEZE, HorrorDirector.phase(1600, 2100))
        assertEquals(EffectPhase.RECOVER, HorrorDirector.phase(1800, 2100))
        assertEquals(EffectPhase.NORMAL, HorrorDirector.phase(2100, 2100))
        assertEquals(original, HorrorDirector.render(original, EffectPhase.DISTORT, 0))
    }
}
