package com.aislebyte.core

object StageMachine {
    private const val AI = """(?:다른\s*(?:ai|에이아이)|(?:an)?other\s+ai|chatgpt|챗지피티|claude|클로드|gemini|제미나이)"""
    private val sentences = Regex("""[^.!?。！？\n]+[.!?。！？]?""")
    private val englishUse = Regex(
        """^\s*(?:(?:today|yesterday|earlier|actually|also)\s+)?I(?:['’](?:ve|m)|\s+(?:have|am))?\s+(?:also\s+|just\s+)?(?:use[d]?|using|asked|tried|(?:talked|spoke|chatted|chatting)\s+(?:to|with))\s+$AI\b""",
        RegexOption.IGNORE_CASE,
    )
    private val koreanUse = Regex(
        """(?<![가-힣a-z0-9])$AI(?:랑|과|와|한테|에게|로|를|을|는|도)?(?:도|는)?\s*(?:사용했|사용해\s*봤|썼|써\s*봤|얘기했|이야기했|대화했|쓰고\s*있|대화\s*중|사용하고\s*있|(?:[가-힣]+\s+){0,3}(?:물어봤|보여줬|연습(?:을)?\s*(?:해\s*봤|했)))(?:어(?:요)?|다|습니다|음|는데(?:요)?|거든(?:요)?)?(?=$|[\s.!。！])""",
        RegexOption.IGNORE_CASE,
    )
    private val markedSubject = Regex("""(?:^|\s)([가-힣]+(?:이|가|은|는))(?=\s|$)""")
    private val firstPerson = setOf("나는", "내가", "저는", "제가")
    private val timeTopics = setOf("오늘은", "어제는", "방금은", "이번에는", "요즘은", "지금은", "아까는", "최근에는")
    private val reportedSpeech = Regex("""(?:다고|다는|라고|라는)\s*(?:했|말|친구|얘기|이야기)""")
    private val negatedAction = Regex("""(?:^|\s)(?:안|못)\s|(?:하지|쓰지|보지)\s*않""")
    private val contrasts = Regex("""지만\s*|[,，;]""")

    fun mentionsPersonalUse(text: String): Boolean = sentences.findAll(text).any { sentence ->
        val value = sentence.value.trimEnd()
        !value.endsWith('?') && !value.endsWith('？') && !reportedSpeech.containsMatchIn(value) &&
            contrasts.split(value).any { clause ->
                englishUse.containsMatchIn(clause) || koreanUse.find(clause)?.let { use ->
                    val prefix = clause.substring(0, use.range.first)
                    val subject = markedSubject.findAll(prefix).map { it.groupValues[1] }.lastOrNull { it !in timeTopics }
                    (subject == null || subject in firstPerson) && !negatedAction.containsMatchIn(clause)
                } == true
            }
    }

    fun allows(from: Stage, to: Stage): Boolean = to.ordinal <= from.ordinal + 1
    fun conversationEmotion(stage: Stage): Emotion = if (stage == Stage.ASSISTANT) Emotion.CALM else Emotion.WARM
}
/** Deliberately accepts only the small, flat story contract. No objects, escapes, extra or duplicate keys. */
object StrictStoryParser {
    private val motionField = Regex("""\s*"motion"\s*:\s*("[A-Z0-9:;\- ]{0,200}")\s*""")
    private val scoreField = Regex("""\s*"program"\s*:\s*("[A-Za-z0-9_:; ]{1,320}")\s*""")
    private val layerField = Regex("""\s*"layers"\s*:\s*("[A-Z0-9:;\- ]{0,320}")\s*""")
    private val optionalEmptyString = Regex("""\s*"(route|motif)"\s*:\s*("")\s*""")
    internal fun flatFields(json: String): Map<String, String>? {
        if (json.length > 1408 || (json.length > 1088 && !json.contains("\"program\"")) ||
            (json.length > 768 && !json.contains("\"layers\"") && !json.contains("\"program\""))) return null
        val unwrapped = ModelReplyText.unwrap(json)
        val body = unwrapped.trim().takeIf { it.startsWith('{') && it.endsWith('}') }?.drop(1)?.dropLast(1) ?: return null
        val parts = body.split(',')
        val fields = mutableMapOf<String, String>()
        for (part in parts) {
            if (part.trimStart().startsWith("\"program\"")) {
                val score = scoreField.matchEntire(part) ?: return null
                if (fields.put("program", score.groupValues[1]) != null) return null
                continue
            }
            if (part.trimStart().startsWith("\"layers\"")) {
                val layer = layerField.matchEntire(part) ?: return null
                if (fields.put("layers", layer.groupValues[1]) != null) return null
                continue
            }
            if (part.trimStart().startsWith("\"motion\"")) {
                val move = motionField.matchEntire(part) ?: return null
                if (fields.put("motion", move.groupValues[1]) != null) return null
                continue
            }
            optionalEmptyString.matchEntire(part)?.let { empty ->
                if (fields.put(empty.groupValues[1], empty.groupValues[2]) != null) return null
                continue
            }
            val pair = Regex("\\s*\"([A-Za-z][A-Za-z0-9]*)\"\\s*:\\s*(\"[A-Z_]+\"|0|[1-9][0-9]*)\\s*").matchEntire(part) ?: return null
            if (fields.put(pair.groupValues[1], pair.groupValues[2]) != null) return null
        }
        return fields
    }

    fun parse(json: String): StoryProposal? {
        val fields = flatFields(json) ?: return null
        if (fields.size !in setOf(3, SceneWire.keys.size, SceneWire.storyboardKeys.size) ||
            (fields.size == 3 && json.length > 256)) return null
        val type = if (fields["type"] == "\"DISPLAY_GLITCH\"") EventType.JEALOUS_GLITCH
            else EventType.entries.find { "\"${it.name}\"" == fields["type"] } ?: return null
        val duration = fields["durationMs"]?.toLongOrNull() ?: return null
        val intensity = fields["intensity"]?.toIntOrNull() ?: return null
        if (type == EventType.JEALOUS_GLITCH) return if (fields.keys == setOf("type", "durationMs", "intensity")) StoryProposal(type,duration,intensity) else null
        val plan = SceneWire.parse(fields) ?: return null
        if (plan.steps.sumOf { it.durationMs } + SceneRules.RECOVERY_MS != duration) return null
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
                context != null && context == event.director && scene != null &&
                    (event.source != StorySource.CLOUD || !context.repeats(scene)) && SceneRules.valid(scene,event.proposal.durationMs,event.proposal.intensity,context)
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
