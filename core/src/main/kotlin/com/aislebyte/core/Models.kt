package com.aislebyte.core

enum class Stage { ASSISTANT, COMPANION, OBSESSION }
enum class ChatMode { NORMAL, GLITCH }
enum class Emotion { CALM, WARM, JEALOUS, THINKING, LISTENING }
enum class Language { KO, EN }
enum class Role { USER, MIRA, MEMORY_SOURCE }
enum class Evidence { USER_STATEMENT, VERIFIED_OBSERVATION, AI_INFERENCE }
enum class Provider { ON_DEVICE, SCRIPTED_DEMO }
enum class Availability { AVAILABLE, UNAVAILABLE, DOWNLOADABLE, DOWNLOADING, NOT_CONFIGURED, FAILED }
enum class ConsentScope { HISTORY, MEMORY, RECALL, HORROR, CLOUD_STORY, APP_USAGE }
enum class DialogueCue { NORMAL, JEALOUS_REACTION, APP_USAGE_REACTION }
enum class InteractionPhase { IDLE, REPLYING, PLANNING, REACTING }
enum class StorySource { SCRIPTED_DEMO, CLOUD, LOCAL_RULES }
data class Consent(val history: Boolean = false, val memory: Boolean = false, val recall: Boolean = false, val horror: Boolean = false, val cloudStory: Boolean = false, val appUsage: Boolean = false)
data class Revision(val conversation: Long = 0, val memory: Long = 0, val consent: Long = 0, val stage: Long = 0, val generation: Long = 0)
data class Message(
    val id: String, val turn: Long, val role: Role, val text: String, val provider: Provider? = null,
    val memorySourceIds: List<String> = emptyList(),
) {
    val isMemorySource get() = role == Role.USER || role == Role.MEMORY_SOURCE
}
data class Memory(val id: String, val ownerId: String, val sourceMessageId: String, val text: String, val evidence: Evidence = Evidence.USER_STATEMENT, val revision: Long = 0, val supersedes: String? = null,
    val previousIds: Set<String> = emptySet(), val incompleteLineage: Boolean = false,
) {
    /** This record and every earlier revision known to have led to it. */
    val lineageIds: Set<String> get() = previousIds + id + listOfNotNull(supersedes)
}
data class StoredData(
    val ownerId: String = "local", val messages: List<Message> = emptyList(), val memories: List<Memory> = emptyList(),
    val consent: Consent = Consent(), val revision: Revision = Revision(), val stage: Stage = Stage.ASSISTANT,
    val language: Language = Language.KO, val intensity: Int = 0, val nextTurn: Long = 1, val nextEventSequence: Long = 1,
) {
    // Keep legacy stage values readable by the encrypted store and the director wire protocol.
    val chatMode: ChatMode get() = if (stage == Stage.OBSESSION && consent.horror && intensity > 0) ChatMode.GLITCH else ChatMode.NORMAL

    internal val activeMemoryEvidence by lazy { MemoryRetrieval.activeEvidence(this) }

    /** The record an edit would replace, or null when the session would refuse that edit. */
    fun correctableMemory(id: String, text: String): Memory? =
        memories.find { it.id == id && it.ownerId == ownerId }
            ?.takeIf { consent.memory && text.isNotBlank() && text.length <= 1000 }

    /** Resolves references against the current consent, answer and active memory source records. */
    fun memorySourcesFor(message: Message): List<Memory> {
        if (message.memorySourceIds.isEmpty() || messages.firstOrNull { it.id == message.id } != message) return emptyList()
        return resolveMemorySources(message)
    }

    /** Remove obsolete links from history without changing the text of any answer. */
    fun withActiveMemorySources(): StoredData {
        if (messages.none { it.memorySourceIds.isNotEmpty() }) return this
        val updated = messages.map { message ->
            val ids = resolveMemorySources(message).map(Memory::id)
            if (ids == message.memorySourceIds) message else message.copy(memorySourceIds = ids)
        }
        return if (updated == messages) this else copy(messages = updated)
    }

    private fun resolveMemorySources(message: Message): List<Memory> {
        if (message.role != Role.MIRA || message.provider != Provider.ON_DEVICE || message.memorySourceIds.isEmpty()) return emptyList()
        return message.memorySourceIds.asSequence().distinct().mapNotNull(activeMemoryEvidence.memories::get)
            .take(DialoguePrompt.MAX_MEMORY_RECORDS).toList()
    }
}
interface LocalStore { suspend fun load(): StoredData; suspend fun save(data: StoredData) }
data class DialogueContext(
    val stage: Stage,
    val language: Language,
    val messages: List<Message>,
    val memories: List<Memory>,
    val demo: Boolean,
    val cue: DialogueCue = DialogueCue.NORMAL,
    val pendingUserCount: Int = 1,
    val delivery: SceneDelivery? = null,
    val spokenHorror: Boolean = false,
)
sealed interface DialogueResult {
    data class Generated(
        val text: String, val provider: Provider, val memorySourceIds: List<String> = emptyList(),
    ) : DialogueResult
    data class Unavailable(val reason: Availability) : DialogueResult
}
interface PrivateDialogueEngine {
    suspend fun status(): Availability
    suspend fun reply(context: DialogueContext): DialogueResult
    suspend fun chooseScene(context: PrivateSceneContext): ScenePerformance = ScenePerformance(SceneUse.SKIP)
}
enum class EventType { JEALOUS_GLITCH, DIRECTED_SCENE }
data class AbstractStoryContext(
    val stage: Stage,
    val emotion: Emotion,
    val intensity: Int,
    val sequence: Long,
    val director: DirectorContext? = null,
    val trigger: EventTrigger = director?.trigger ?: EventTrigger.CHAT,
) {
    init {
        require(intensity in 0..2 && sequence > 0)
        require(director == null || director.trigger == trigger)
    }

    fun toWire(): String = serialize(sequence)

    fun toCloudWire(): String {
        require(trigger == EventTrigger.CHAT)
        // The local sequence also advances for private usage events.
        val mode = if (stage == Stage.OBSESSION) ChatMode.GLITCH else ChatMode.NORMAL
        return "{\"mode\":\"${mode.name}\",\"intensity\":$intensity" +
            (director?.let { ",\"director\":${it.toWire()}" } ?: "") + "}"
    }

    private fun serialize(sequence: Long?): String =
        "{\"stage\":\"${stage.name}\",\"emotion\":\"${emotion.name}\",\"intensity\":$intensity" +
            (sequence?.let { ",\"sequence\":$it" } ?: "") +
            (director?.let { ",\"director\":${it.toWire()}" } ?: "") + "}"
}
data class StoryProposal(val type: EventType, val durationMs: Long, val intensity: Int, val scene: ScenePlan? = null)
interface AbstractStoryPlanner {
    suspend fun propose(context: AbstractStoryContext): StoryProposal?
    suspend fun propose(context: AbstractStoryContext, stillCurrent: () -> Boolean): StoryProposal? =
        if (stillCurrent()) propose(context) else null
}
enum class EventTrigger { CHAT, APP_USAGE }
data class AiUsageSignal(val id: String) { init { require(id.matches(Regex("[A-Za-z0-9-]{1,64}"))) } }
data class EventEnvelope(val id: String, val proposal: StoryProposal, val revision: Revision, val sequence: Long, val source: StorySource = StorySource.SCRIPTED_DEMO, val trigger: EventTrigger = EventTrigger.CHAT, val director: DirectorContext? = null)
enum class EffectPhase { NORMAL, EXPRESSION, GLITCH, DISTORT, FREEZE, RECOVER }
data class ActiveEffect(
    val envelope: EventEnvelope,
    val targetMessageId: String?,
    val vocalDelivery: SceneDelivery? = null,
) {
    private val drawn = mutableSetOf<DrawnStroke>()

    @Synchronized fun markStrokeDrawn(beat: SceneEffect, cue: LayerCue) {
        if (cue.op != LayerOp.TRACE) return
        val index = envelope.proposal.scene?.steps?.find { it.effect == beat }?.layers?.indexOf(cue) ?: return
        if (index >= 0) drawn.add(DrawnStroke(beat, index))
    }

    @Synchronized fun drawnStrokes(): Set<DrawnStroke> = drawn.toSet()

    // Local, in-memory playback instructions. Copying an envelope rebuilds its timeline.
    val timeline = envelope.proposal.run { scene?.let { SceneTimeline.prepare(it, durationMs, intensity) } }
}
enum class Notice { READY, LOCAL_UNAVAILABLE, NOT_CONFIGURED, DOWNLOADABLE, DOWNLOADING, FAILED, CANCELLED, STALE, BUSY, DUPLICATE, INVALID_INPUT, SAVED, MEMORY_REQUIRES_CONSENT, INVALID_SOURCE, CLOUD_DISABLED }
data class ReplyRetryTarget(val userId: String, val previousReplyId: String?)

data class ChatState(val data: StoredData = StoredData(), val loaded: Boolean = false, val busy: Boolean = false, val activeRequestId: String? = null, val demo: Boolean = false, val emotion: Emotion = Emotion.CALM, val bond: Int = 0, val notice: Notice = Notice.READY, val effect: ActiveEffect? = null, val interactionPhase: InteractionPhase = InteractionPhase.IDLE, val usageAccess: Boolean = false,
    val directorPreferences: DirectorPreferences = DirectorPreferences(), val directorHistory: DirectorHistory = DirectorHistory(),
    val lastRequestStartTurn: Long? = null,
    val usageDirectorHistory: DirectorHistory = DirectorHistory(),
) {
    internal fun directorHistoryFor(trigger: EventTrigger): DirectorHistory =
        if (trigger == EventTrigger.APP_USAGE) usageDirectorHistory else directorHistory

    val acceptsChatMessage: Boolean
        get() = loaded && (!busy || interactionPhase == InteractionPhase.REPLYING ||
            (activeRequestId != null && data.messages.lastOrNull { it.role == Role.USER }?.id == activeRequestId))

    val replyRetryTarget: ReplyRetryTarget?
        get() {
            if (!loaded || busy || effect != null) return null
            val user = data.messages.lastOrNull { it.role == Role.USER } ?: return null
            val reply = data.messages.lastOrNull { it.role == Role.MIRA && it.turn == user.turn }
            return ReplyRetryTarget(user.id, reply?.id)
        }
}
