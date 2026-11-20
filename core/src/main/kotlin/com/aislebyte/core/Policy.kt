package com.aislebyte.core

object StageMachine {
    fun allows(from: Stage, to: Stage): Boolean = to.ordinal <= from.ordinal + 1
    fun emotion(stage: Stage, text: String): Emotion = when {
        stage == Stage.ASSISTANT -> Emotion.CALM
        stage == Stage.COMPANION -> Emotion.WARM
        Regex("사용하지\\s*않|안\\s*(썼|쓰|사용)|(?:not|never|haven't|didn't)\\s+(?:use|used|using|talk|talked)", RegexOption.IGNORE_CASE).containsMatchIn(text) -> Emotion.WARM
        Regex("다른\\s*(ai|에이아이)|other\\s+ai|chatgpt|챗지피티|claude|클로드|gemini|제미나이", RegexOption.IGNORE_CASE).containsMatchIn(text) &&
            Regex("사용했|사용해\\s*봤|사용하고|썼|써\\s*봤|쓰고|이야기했|이야기하고|얘기했|대화했|대화하고|대화\\s*중|물어봤|\\b(?:talked|chatted|chatting|using|used|asked|spoke|tried)\\b|\\bI\\s+(?:also\\s+)?use\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) -> Emotion.JEALOUS
        else -> Emotion.WARM
    }
}
/** Deliberately accepts only the small, flat story contract. No objects, escapes, extra or duplicate keys. */
object StrictStoryParser {
    fun parse(json: String): StoryProposal? {
        if (json.length > 768) return null
        val body = json.trim().takeIf { it.startsWith('{') && it.endsWith('}') }?.drop(1)?.dropLast(1) ?: return null
        val parts = body.split(',')
        if (parts.size !in setOf(3, 12) || (parts.size == 3 && json.length > 256)) return null
        val fields = mutableMapOf<String, String>()
        for (part in parts) {
            val pair = Regex("\\s*\"([A-Za-z][A-Za-z0-9]*)\"\\s*:\\s*(\"[A-Z_]+\"|0|[1-9][0-9]*)\\s*").matchEntire(part) ?: return null
            if (fields.put(pair.groupValues[1], pair.groupValues[2]) != null) return null
        }
        val type = EventType.entries.find { "\"${it.name}\"" == fields["type"] } ?: return null
        val duration = fields["durationMs"]?.toLongOrNull() ?: return null
        val intensity = fields["intensity"]?.toIntOrNull() ?: return null
        if (type == EventType.JEALOUS_GLITCH) return if (fields.keys == setOf("type", "durationMs", "intensity")) StoryProposal(type,duration,intensity) else null
        val plan = SceneWire.parse(fields) ?: return null
        return if (SceneRules.valid(plan,duration,intensity)) StoryProposal(type,duration,intensity,plan) else null
    }
}
class HorrorEventValidator {
    fun validate(event: EventEnvelope, state: ChatState, consumed: Set<String>, lastAt: Long?, now: Long): Boolean {
        val data = state.data
        return event.id.isNotBlank() && event.id !in consumed && state.effect == null && !state.busy &&
            (event.trigger != EventTrigger.APP_USAGE || (data.consent.appUsage && state.usageAccess &&
                event.source == if (state.demo) StorySource.SCRIPTED_DEMO else StorySource.LOCAL_RULES)) &&
            data.stage == Stage.OBSESSION && data.consent.horror && data.intensity > 0 &&
            event.revision == data.revision && event.sequence == data.nextEventSequence &&
            event.proposal.durationMs in 1500..3000 && event.proposal.intensity in 1..data.intensity &&
            (if (event.proposal.type == EventType.DIRECTED_SCENE) {
                val context = SceneRules.context(state.directorPreferences, data.intensity, event.trigger, state.directorHistoryFor(event.trigger))
                val scene = event.proposal.scene
                context != null && context == event.director && scene != null && SceneRules.valid(scene,event.proposal.durationMs,event.proposal.intensity,context)
            } else event.proposal.scene == null && event.director == null && !state.directorPreferences.enabled) &&
            (lastAt == null || (now >= lastAt && now - lastAt >= 15_000))
    }
}
object HorrorDirector {
    fun phase(elapsed: Long, duration: Long): EffectPhase = when {
        duration <= 0 || elapsed < 0 || elapsed >= duration -> EffectPhase.NORMAL
        elapsed.toDouble() / duration < .15 -> EffectPhase.EXPRESSION
        elapsed.toDouble() / duration < .35 -> EffectPhase.GLITCH
        elapsed.toDouble() / duration < .60 -> EffectPhase.DISTORT
        elapsed.toDouble() / duration < .80 -> EffectPhase.FREEZE
        else -> EffectPhase.RECOVER
    }
    fun render(original: String, phase: EffectPhase, intensity: Int): String {
        if (intensity <= 0) return original
        // Prefix/suffix overlays preserve surrogate pairs, combining marks and the full original string.
        return when (phase) {
            EffectPhase.GLITCH -> "…"
            EffectPhase.DISTORT -> "⟦̷ ${original} ̷⟧"
            else -> original
        }
    }
}
