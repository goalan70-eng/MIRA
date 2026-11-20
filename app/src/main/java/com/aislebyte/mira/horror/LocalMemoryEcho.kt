package com.aislebyte.mira.horror

import com.aislebyte.core.ChatState
import com.aislebyte.core.EffectPhase
import com.aislebyte.core.EventTrigger
import com.aislebyte.core.EventType
import com.aislebyte.core.SceneEffect
import com.aislebyte.core.SceneRules
import com.aislebyte.core.Stage
import com.aislebyte.core.StorySource

private const val MAX_ECHO_LENGTH = 96

/** Display an intact local source only during the active chat reaction's distortion phase. */
internal fun localMemoryEcho(state: ChatState, visiblePhase: EffectPhase): String? {
    if (visiblePhase != EffectPhase.DISTORT || !state.loaded || state.busy || state.demo) return null
    val effect = state.effect ?: return null
    val replyId = effect.memoryEchoReplyId ?: return null
    val event = effect.envelope
    val data = state.data
    val consent = data.consent
    if (replyId != effect.targetMessageId || event.trigger != EventTrigger.CHAT || event.source != StorySource.CLOUD ||
        data.stage != Stage.OBSESSION || !consent.horror || !consent.cloudStory || event.revision != data.revision ||
        event.id.isBlank() || event.sequence <= 0 || event.sequence != data.nextEventSequence - 1 ||
        data.intensity !in 1..2 || event.proposal.intensity !in 1..data.intensity || event.proposal.durationMs !in 1500..3000) return null

    val proposal = event.proposal
    if (proposal.type == EventType.DIRECTED_SCENE) {
        val scene = proposal.scene ?: return null
        val director = SceneRules.context(state.directorPreferences, data.intensity, event.trigger, state.directorHistory)
        if (director == null || director != event.director || scene.steps.none { it.effect == SceneEffect.TEXT_DISTORT } ||
            !SceneRules.valid(scene, proposal.durationMs, proposal.intensity, director)) return null
    } else if (proposal.scene != null || event.director != null || state.directorPreferences.enabled) return null

    val reply = data.messages.singleOrNull { it.id == replyId } ?: return null
    return data.memorySourcesFor(reply).firstOrNull()?.text?.takeIf(::isCompactEcho)
}

private fun isCompactEcho(text: String): Boolean = text.length in 1..MAX_ECHO_LENGTH && text.codePoints().noneMatch { codePoint ->
    when (Character.getType(codePoint)) {
        Character.CONTROL.toInt(), Character.SURROGATE.toInt(),
        Character.LINE_SEPARATOR.toInt(), Character.PARAGRAPH_SEPARATOR.toInt() -> true
        Character.FORMAT.toInt() -> codePoint != 0x200C && codePoint != 0x200D
        else -> false
    }
}
