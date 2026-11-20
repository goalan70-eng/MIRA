package com.aislebyte.mira.horror

import com.aislebyte.core.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalMemoryEchoTest {
    private val source = Message("source", 1, Role.USER, "저녁에는 보리차를 마셔요 👩🏽‍🚀")
    private val memory = Memory("memory", "local", source.id, source.text)
    private val answer = Message("answer", 2, Role.MIRA, "일반 답변", Provider.ON_DEVICE, listOf(memory.id))
    private val reaction = Message("reaction", 3, Role.MIRA, "짧은 반응", Provider.ON_DEVICE, listOf(memory.id))
    private val data = StoredData(
        messages = listOf(source, answer, reaction),
        memories = listOf(memory),
        consent = Consent(history = true, memory = true, recall = true, horror = true, cloudStory = true),
        stage = Stage.OBSESSION,
        intensity = 2,
        nextTurn = 4,
        nextEventSequence = 2,
    )
    private val envelope = EventEnvelope("event", StoryProposal(EventType.JEALOUS_GLITCH, 2100, 2),
        data.revision, 1, StorySource.CLOUD)
    private val effect = ActiveEffect(envelope, reaction.id, memoryEchoReplyId = reaction.id)
    private val state = ChatState(data = data, loaded = true, emotion = Emotion.JEALOUS, effect = effect)

    @Test fun exposesOneWholeSourceOnlyDuringDistortion() {
        for (phase in EffectPhase.entries) {
            assertEquals(if (phase == EffectPhase.DISTORT) source.text else null, localMemoryEcho(state, phase))
        }
    }

    @Test fun skipsDirectedCloseUpWithoutAValidatedDistortionStep() {
        val preferences = DirectorPreferences(enabled = true, closeUp = true, reducedMotion = false)
        val context = SceneRules.context(preferences, 2, EventTrigger.CHAT)!!
        val pause = SceneStep(SceneEffect.PAUSE, 500)
        val freeze = SceneStep(SceneEffect.AVATAR_FREEZE, 500)
        val closeUp = SceneStep(SceneEffect.AVATAR_CLOSE_UP, 200)
        val distortion = SceneStep(SceneEffect.TEXT_DISTORT, 700)
        val directed = envelope.copy(director = context, proposal = StoryProposal(EventType.DIRECTED_SCENE, 1500, 2,
            ScenePlan(SceneStyle.ECHO, listOf(pause, freeze, closeUp))))
        val staged = state.copy(directorPreferences = preferences, effect = effect.copy(envelope = directed))
        assertNull(localMemoryEcho(staged, EffectPhase.DISTORT))
        val withText = directed.copy(proposal = StoryProposal(EventType.DIRECTED_SCENE, 1500, 2,
            ScenePlan(SceneStyle.ECHO, listOf(pause, distortion))))
        assertEquals(source.text, localMemoryEcho(staged.copy(effect = effect.copy(envelope = withText)), EffectPhase.DISTORT))
    }

    @Test fun permissionAndLiveEventAreRecheckedBeforeRendering() {
        val consent = data.consent
        val ineligible = listOf(
            state.copy(effect = null),
            state.copy(loaded = false),
            state.copy(busy = true),
            state.copy(demo = true),
            state.copy(data = data.copy(stage = Stage.COMPANION)),
            state.copy(data = data.copy(intensity = 0)),
            state.copy(data = data.copy(consent = consent.copy(horror = false))),
            state.copy(data = data.copy(consent = consent.copy(history = false))),
            state.copy(data = data.copy(consent = consent.copy(memory = false))),
            state.copy(data = data.copy(consent = consent.copy(recall = false))),
            state.copy(data = data.copy(consent = consent.copy(cloudStory = false))),
            state.copy(data = data.copy(revision = Revision(memory = 1))),
            state.copy(data = data.copy(nextEventSequence = 3)),
            state.copy(effect = effect.copy(envelope = envelope.copy(trigger = EventTrigger.APP_USAGE))),
            state.copy(effect = effect.copy(envelope = envelope.copy(source = StorySource.SCRIPTED_DEMO))),
            state.copy(effect = effect.copy(memoryEchoReplyId = null)),
            state.copy(effect = effect.copy(targetMessageId = answer.id)),
        )
        ineligible.forEach { assertNull(localMemoryEcho(it, EffectPhase.DISTORT)) }
    }

    @Test fun anEarlierAnswerCannotSubstituteForTheReactionsOwnVerifiedSource() {
        val withoutReferences = data.copy(messages = listOf(source, answer, reaction.copy(memorySourceIds = emptyList())))
        val foreignMemory = data.copy(memories = listOf(memory.copy(ownerId = "other")))
        val revised = data.copy(memories = listOf(memory, memory.copy(id = "replacement", supersedes = memory.id, revision = 1)))
        val malformedTarget = data.copy(messages = data.messages + reaction)
        val demoReaction = data.copy(messages = listOf(source, answer, reaction.copy(provider = Provider.SCRIPTED_DEMO)))
        for (updated in listOf(withoutReferences, foreignMemory, revised, malformedTarget, demoReaction)) {
            assertNull(localMemoryEcho(state.copy(data = updated), EffectPhase.DISTORT))
        }
    }

    @Test fun oversizedMultilineAndControlCharacterSourcesAreOmittedWhole() {
        val invalid = listOf("가".repeat(120), "첫 줄\n두 번째 줄", "앞\u202E뒤", "앞\uD800뒤")
        for (text in invalid) {
            val updated = data.copy(messages = listOf(source.copy(text = text), answer, reaction),
                memories = listOf(memory.copy(text = text)))
            assertNull(localMemoryEcho(state.copy(data = updated), EffectPhase.DISTORT))
        }
    }
}
