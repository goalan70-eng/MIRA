package com.aislebyte.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.job
import kotlinx.coroutines.delay
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/** All acceptance, storage and invalidation share one lock. Model calls never hold it. */
class ChatSession(
    private val store: LocalStore,
    private val engine: PrivateDialogueEngine,
    private val planner: AbstractStoryPlanner? = null,
    private val cloudBuildEnabled: Boolean = false,
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
    initialLanguage: Language = Language.KO,
    private val usageAccessCheck: () -> Boolean = { true },
) {
    private val lock = Mutex()
    private val mutable = MutableStateFlow(ChatState(data = StoredData(language = initialLanguage)))
    val state = mutable.asStateFlow()
    private val requestIds = mutableSetOf<String>()
    private var activeDialogue: ActiveDialogue? = null
    private data class ActiveDialogue(val id: String, val job: Job, val firstTurn: Long, val unanswered: Boolean = true)
    private data class DialogueWork(
        val revision: Revision,
        val turn: Long,
        val context: DialogueContext,
        val requestText: String,
        val retry: ReplyRetryTarget? = null,
    )
    private val consumedEvents = mutableSetOf<String>()
    private var lastEventAt: Long? = null
    private var lastCloudAt: Long? = null
    private var lastUsageAt: Long? = null
    private val consumedUsageSignals = mutableSetOf<String>()
    private data class PendingStory(val requestId: String, val revision: Revision, val context: AbstractStoryContext, val demo: Boolean) {
        val requiresUsage get() = context.trigger == EventTrigger.APP_USAGE
        val source get() = when {
            demo -> StorySource.SCRIPTED_DEMO
            requiresUsage -> StorySource.LOCAL_RULES
            else -> StorySource.CLOUD
        }
    }

    suspend fun initialize() = lock.withLock {
        try {
            val loaded = store.load()
            val memories = if (loaded.consent.history && loaded.consent.memory) loaded.memories else emptyList()
            val corrections = memories.filter { it.ownerId == loaded.ownerId && it.supersedes != null }.associateBy { it.sourceMessageId }
            // Older versions stored active memory corrections as regular user turns.
            val messages = if (loaded.consent.history) loaded.messages.map { message ->
                if (message.role == Role.USER && corrections[message.id]?.text == message.text) message.copy(role = Role.MEMORY_SOURCE)
                else message
            } else emptyList()
            val data = loaded.copy(messages = messages).withMemories(memories)
            mutable.value = ChatState(data = data, loaded = true)
            requestIds.addAll(data.messages.filter { it.role == Role.USER }.map { it.id })
        } catch (_: Exception) {
            mutable.value = ChatState(data = StoredData(language = mutable.value.data.language), notice = Notice.FAILED)
        }
    }

    private suspend fun persist(d: StoredData) {
        store.save(d.copy(messages = if (d.consent.history) d.messages else emptyList(), memories = if (d.consent.history && d.consent.memory) d.memories else emptyList()))
    }
    private suspend fun commit(next: ChatState) {
        persist(next.data)
        mutable.value = next
    }
    private fun invalidated(s: ChatState, data: StoredData): ChatState = s.recordEndedScene(interrupted = true).copy(
        data = data.copy(revision = data.revision.copy(generation = data.revision.generation + 1)),
        busy = false, activeRequestId = null, effect = null, emotion = Emotion.CALM, interactionPhase = InteractionPhase.IDLE,
    )

    private fun ChatState.recordEndedScene(interrupted: Boolean): ChatState {
        val envelope = effect?.envelope ?: return this
        val scene = envelope.proposal.scene ?: return this
        val history = DirectorHistory(scene.style, scene.steps.mapTo(mutableSetOf(), SceneStep::effect), interrupted)
        return if (envelope.trigger == EventTrigger.APP_USAGE) copy(usageDirectorHistory = history)
        else copy(directorHistory = history)
    }

    private fun directorContext(s: ChatState, trigger: EventTrigger = EventTrigger.CHAT) =
        SceneRules.context(s.directorPreferences, s.data.intensity, trigger, s.directorHistoryFor(trigger))
    private fun canPlan(s: ChatState, trigger: EventTrigger = EventTrigger.CHAT) = !s.directorPreferences.enabled || directorContext(s,trigger) != null
    private fun storyContext(s: ChatState, emotion: Emotion, trigger: EventTrigger = EventTrigger.CHAT): AbstractStoryContext {
        val director = directorContext(s,trigger)
        return AbstractStoryContext(s.data.stage, emotion, director?.intensityLimit ?: s.data.intensity, s.data.nextEventSequence, director, trigger)
    }
    /** Session-only settings. A changed capability snapshot invalidates in-flight scene work. */
    suspend fun configureDirector(preferences: DirectorPreferences) = change { s ->
        if (s.directorPreferences == preferences) s else {
            val pending = s.effect != null || s.interactionPhase in setOf(InteractionPhase.PLANNING,InteractionPhase.REACTING)
            val next = if (pending) invalidated(s,s.data) else s
            if (preferences.enabled) next.copy(directorPreferences = preferences)
            else next.copy(directorPreferences = preferences, directorHistory = DirectorHistory(), usageDirectorHistory = DirectorHistory())
        }
    }
    private suspend fun change(block: (ChatState) -> ChatState) = lock.withLock {
        val current = mutable.value
        if (!current.loaded) return@withLock
        try {
            val next = block(current)
            commit(next)
            if (next.activeRequestId != current.activeRequestId) cancelDialogue(current.activeRequestId)
        } catch (_: Exception) {
            // Invalidate in RAM too: a storage failure must not admit an old private response.
            mutable.value = invalidated(current, current.data).copy(loaded = false, notice = Notice.FAILED)
            cancelDialogue(current.activeRequestId)
        }
    }

    private fun cancelDialogue(id: String?) {
        val dialogue = activeDialogue?.takeIf { it.id == id } ?: return
        activeDialogue = null
        dialogue.job.cancel()
    }

    private fun StoredData.withMemories(updated: List<Memory>): StoredData {
        val sources = updated.mapTo(mutableSetOf()) { it.sourceMessageId }
        return copy(memories = updated, messages = messages.filterNot { it.role == Role.MEMORY_SOURCE && it.id !in sources })
            .withActiveMemorySources()
    }
    private fun applyConsent(s: ChatState, consent: Consent): ChatState {
        val c = consent.copy(memory = consent.history && consent.memory, recall = consent.history && consent.memory && consent.recall)
        val d = s.data
        val updated = d.copy(consent = c, messages = if (c.history || !d.consent.history) d.messages else emptyList(),
            revision = d.revision.copy(consent = d.revision.consent + 1, memory = d.revision.memory + 1))
            .withMemories(if (c.memory) d.memories else emptyList())
        return invalidated(s, updated).copy(notice = Notice.READY)
    }
    suspend fun setConsent(consent: Consent) = change { applyConsent(it, consent) }
    suspend fun updateConsent(scope: ConsentScope, allowed: Boolean) = change { s ->
        val c = s.data.consent
        applyConsent(s, when (scope) {
            ConsentScope.HISTORY -> c.copy(history = allowed)
            ConsentScope.MEMORY -> c.copy(memory = allowed)
            ConsentScope.RECALL -> c.copy(recall = allowed)
            ConsentScope.HORROR -> c.copy(horror = allowed)
            ConsentScope.CLOUD_STORY -> c.copy(cloudStory = allowed)
            ConsentScope.APP_USAGE -> c.copy(appUsage = allowed)
        })
    }
    // Permission invalidation must complete even if a foreground scan is cancelled.
    // Persist the last accepted snapshot to cover cancellation just after a reply disk write.
    suspend fun setUsageAccess(granted: Boolean) = withContext(NonCancellable) {
        change { s -> if (s.usageAccess == granted) s else invalidated(s, s.data).copy(usageAccess = granted) }
    }
    private fun usageGranted(): Boolean = runCatching { usageAccessCheck() }.getOrDefault(false)
    suspend fun onAiUsage(signal: AiUsageSignal) {
        val story = lock.withLock {
            val s = mutable.value; val time = now()
            if (!s.loaded || !s.data.consent.appUsage || !s.usageAccess || !usageGranted() || s.data.stage != Stage.OBSESSION ||
                !s.data.consent.horror || s.data.intensity == 0 || !canPlan(s,EventTrigger.APP_USAGE) || s.busy || s.effect != null || signal.id in consumedUsageSignals ||
                (lastEventAt != null && (time < lastEventAt!! || time - lastEventAt!! < 15_000)) ||
                (!s.demo && lastUsageAt?.let { time < it || time - it < 60_000 } == true)) return
            consumedUsageSignals += signal.id
            val requestId = "usage:${signal.id}"
            try { commit(s.copy(busy = true, activeRequestId = requestId, emotion = Emotion.JEALOUS, interactionPhase = InteractionPhase.PLANNING, notice = Notice.READY)) }
            catch (c: CancellationException) { throw c }
            catch (_: Exception) { mutable.value = invalidated(s, s.data).copy(loaded = false, notice = Notice.FAILED); return }
            if (!s.demo) lastUsageAt = time
            PendingStory(requestId, s.data.revision, storyContext(s, Emotion.JEALOUS, EventTrigger.APP_USAGE), s.demo)
        }
        try { runIntegratedStory(story, "") }
        catch (c: CancellationException) { withContext(NonCancellable) { finishCancelled(story.requestId) }; throw c }
    }
    suspend fun setStage(stage: Stage) = change { s ->
        if (!StageMachine.allows(s.data.stage, stage)) s else invalidated(s, s.data.copy(stage = stage, revision = s.data.revision.copy(stage = s.data.revision.stage + 1)))
    }
    suspend fun setLanguage(language: Language) = change { invalidated(it, it.data.copy(language = language)) }
    suspend fun setIntensity(intensity: Int) = change { invalidated(it, it.data.copy(intensity = intensity.coerceIn(0, 2))) }
    suspend fun setDemo(enabled: Boolean) = change { invalidated(it, it.data).copy(demo = enabled, notice = Notice.READY) }
    suspend fun cancel() = change { invalidated(it, it.data).copy(notice = Notice.CANCELLED) }
    suspend fun clearConversation() = lock.withLock {
        val s = mutable.value
        val revision = s.data.revision.copy(conversation = s.data.revision.conversation + 1, memory = s.data.revision.memory + 1)
        // Saving an empty snapshot never decrypts/encrypts private rows, so key loss does not block explicit erasure.
        val data = if (s.loaded) s.data.copy(messages = emptyList(), memories = emptyList(), revision = revision) else StoredData(revision = revision, language = s.data.language)
        try { commit(invalidated(s, data).copy(loaded = true, notice = Notice.READY,
            directorHistory = DirectorHistory(), usageDirectorHistory = DirectorHistory(), lastRequestStartTurn = null)) }
        catch (_: Exception) { mutable.value = invalidated(s, s.data).copy(loaded = false, notice = Notice.FAILED) }
        cancelDialogue(s.activeRequestId)
    }

    suspend fun remember(messageId: String) = change { s ->
        val d = s.data
        val source = d.messages.find { it.id == messageId && it.role == Role.USER }
        when {
            !d.consent.history || !d.consent.memory -> s.copy(notice = Notice.MEMORY_REQUIRES_CONSENT)
            source == null -> s.copy(notice = Notice.INVALID_SOURCE)
            d.memories.any { it.sourceMessageId == messageId } -> s.copy(notice = Notice.DUPLICATE)
            else -> {
                val rev = d.revision.memory + 1
                invalidated(s, d.copy(memories = d.memories + Memory(UUID.randomUUID().toString(), d.ownerId, source.id, source.text, revision = rev), revision = d.revision.copy(memory = rev))).copy(notice = Notice.SAVED)
            }
        }
    }
    suspend fun deleteMemory(id: String) = change { s ->
        val data = s.data
        invalidated(s, data.withMemories(data.memories.filterNot { it.id == id }).copy(revision = data.revision.copy(memory = data.revision.memory + 1)))
    }
    suspend fun correctMemory(id: String, text: String): Boolean {
        var acceptedId: String? = null
        change { s ->
            val old = s.data.memories.find { it.id == id && it.ownerId == s.data.ownerId }
            if (old == null || text.isBlank() || text.length > 1000 || !s.data.consent.memory) s.copy(notice = Notice.INVALID_SOURCE) else {
                val source = Message(UUID.randomUUID().toString(), s.data.nextTurn, Role.MEMORY_SOURCE, text.trim())
                val rev = s.data.revision.memory + 1
                val updated = old.copy(id = UUID.randomUUID().toString(), sourceMessageId = source.id, text = source.text, revision = rev, supersedes = old.id)
                acceptedId = updated.id
                val data = s.data.copy(messages = s.data.messages + source, nextTurn = s.data.nextTurn + 1,
                    revision = s.data.revision.copy(memory = rev)).withMemories(s.data.memories.filterNot { it.id == id } + updated)
                invalidated(s, data).copy(notice = Notice.SAVED)
            }
        }
        // commit publishes only after persistence; a failed write leaves storage locked.
        return mutable.value.loaded && acceptedId != null && mutable.value.data.memories.any { it.id == acceptedId }
    }

    suspend fun send(
        text: String,
        requestId: String = UUID.randomUUID().toString(),
        onAccepted: () -> Unit = {},
    ) = coroutineScope {
        val job = coroutineContext.job
        val ticket = lock.withLock {
            val s = mutable.value
            if (!s.loaded) return@coroutineScope
            if (requestId in requestIds) { mutable.value = s.copy(notice = Notice.DUPLICATE); return@coroutineScope }
            if (!s.acceptsChatMessage) { mutable.value = s.copy(notice = Notice.BUSY); return@coroutineScope }
            if (text.isBlank() || text.length > 1000 || requestId.isBlank()) {
                mutable.value = s.copy(notice = Notice.INVALID_INPUT)
                return@coroutineScope
            }
            val message = Message(requestId, s.data.nextTurn, Role.USER, text.trim())
            val firstTurn = activeDialogue?.takeIf {
                it.id == s.activeRequestId && it.unanswered && s.interactionPhase == InteractionPhase.REPLYING
            }?.firstTurn ?: message.turn
            val data = s.data.copy(messages = s.data.messages + message, nextTurn = s.data.nextTurn + 1)
            try {
                commit(s.recordEndedScene(interrupted = true).copy(data = data, busy = true, activeRequestId = requestId, effect = null, emotion = Emotion.THINKING,
                    notice = Notice.READY, interactionPhase = InteractionPhase.REPLYING,
                    lastRequestStartTurn = firstTurn))
            } catch (c: CancellationException) {
                // If storage wrote before cancellation resumed, restore the last published state.
                withContext(NonCancellable) {
                    try { persist(s.data) } catch (_: Exception) {
                        mutable.value = invalidated(s, s.data).copy(loaded = false, notice = Notice.FAILED)
                        cancelDialogue(s.activeRequestId)
                    }
                }
                throw c
            } catch (_: Exception) {
                mutable.value = invalidated(s, s.data).copy(loaded = false, notice = Notice.FAILED)
                cancelDialogue(s.activeRequestId)
                return@coroutineScope
            }
            requestIds += requestId
            cancelDialogue(s.activeRequestId)
            activeDialogue = ActiveDialogue(requestId, job, firstTurn)
            dialogueWork(data, message.turn, firstTurn, s.demo)
        }
        runDialogue(requestId, ticket, job, onAccepted)
    }

    suspend fun retryLastReply(userId: String, previousReplyId: String?): Unit = coroutineScope {
        val requestId = UUID.randomUUID().toString()
        val job = coroutineContext.job
        val target = ReplyRetryTarget(userId, previousReplyId)
        val ticket = lock.withLock {
            val s = mutable.value
            if (s.replyRetryTarget != target) return@coroutineScope
            val user = s.data.messages.last { it.id == userId }
            // Older saved conversations have no in-session batch marker, so read the contiguous unanswered turns.
            val precedingReply = s.data.messages.lastOrNull { it.role == Role.MIRA && it.turn < user.turn }
            val firstTurn = s.lastRequestStartTurn ?: (precedingReply?.turn?.plus(1) ?: 1L)
            val work = dialogueWork(s.data, user.turn, firstTurn, s.demo, target)
            mutable.value = s.copy(busy = true, activeRequestId = requestId, emotion = Emotion.THINKING,
                notice = Notice.READY, interactionPhase = InteractionPhase.REPLYING)
            activeDialogue = ActiveDialogue(requestId, job, firstTurn, unanswered = previousReplyId == null)
            work
        }
        runDialogue(requestId, ticket, job)
    }

    private fun dialogueWork(
        data: StoredData,
        turn: Long,
        firstTurn: Long,
        demo: Boolean,
        retry: ReplyRetryTarget? = null,
    ): DialogueWork {
        val recent = data.messages.asReversed().asSequence()
            .filter { it.role != Role.MEMORY_SOURCE && it.turn <= turn && it.id != retry?.previousReplyId }
            .take(8).toList().asReversed()
        val requests = recent.filter { it.role == Role.USER && it.turn >= firstTurn }
        val requestText = requests.joinToString("\n") { it.text }
        return DialogueWork(data.revision, turn, DialogueContext(data.stage, data.language, recent,
            MemoryRetrieval.search(data, requestText, limit = 8), demo, pendingUserCount = requests.size), requestText, retry)
    }

    private suspend fun runDialogue(requestId: String, ticket: DialogueWork, job: Job, onAccepted: () -> Unit = {}) {
        try {
            onAccepted()
            val result = try { withTimeoutOrNull(30_000) { engine.reply(ticket.context) } ?: DialogueResult.Unavailable(Availability.FAILED) }
            catch (c: CancellationException) { throw c }
            catch (_: Exception) { DialogueResult.Unavailable(Availability.FAILED) }
            val story = acceptDialogueResult(requestId, ticket, result)
            if (story != null) runIntegratedStory(story, ticket.requestText)
        } catch (cancelled: CancellationException) {
            // Covers inference, acceptance-lock waiting, and transactional response persistence.
            withContext(NonCancellable) { finishCancelled(requestId) }
            throw cancelled
        } finally {
            withContext(NonCancellable) { lock.withLock {
                if (activeDialogue?.job === job) activeDialogue = null
            } }
        }
    }

    private suspend fun acceptDialogueResult(requestId: String, ticket: DialogueWork, result: DialogueResult): PendingStory? = lock.withLock {
            val demo = ticket.context.demo
            val revision = ticket.revision
            val s = mutable.value
            if (s.activeRequestId != requestId || s.data.revision != revision) return@withLock null
            try {
                when (result) {
                    is DialogueResult.Generated -> {
                        if (result.text.isBlank() || (result.provider == Provider.SCRIPTED_DEMO) != demo) {
                            commit(s.copy(busy = false, activeRequestId = null, emotion = Emotion.CALM, notice = Notice.FAILED, interactionPhase = InteractionPhase.IDLE)); return@withLock null
                        }
                        val message = result.toMessage(ticket.turn, ticket.context)
                        val emotion = StageMachine.emotion(s.data.stage, ticket.requestText)
                        val time = now()
                        val eligible = ticket.retry == null && emotion == Emotion.JEALOUS && s.data.stage == Stage.OBSESSION &&
                            s.data.consent.horror && s.data.intensity > 0 && canPlan(s) &&
                            (lastEventAt == null || (time >= lastEventAt!! && time - lastEventAt!! >= 15_000)) &&
                            (demo || (cloudBuildEnabled && planner != null && s.data.consent.cloudStory && (lastCloudAt == null || time - lastCloudAt!! >= 60_000)))
                        val records = s.data.messages
                        val previousReplyId = ticket.retry?.previousReplyId
                        val messages = when {
                            previousReplyId != null -> records.map { if (it.id == previousReplyId) message else it }
                            ticket.retry != null -> {
                                val index = records.indexOfLast { it.turn <= ticket.turn } + 1
                                records.take(index) + message + records.drop(index)
                            }
                            else -> records + message
                        }
                        val next = s.copy(data = s.data.copy(messages = messages), busy = eligible,
                            activeRequestId = if (eligible) requestId else null, emotion = emotion,
                            bond = if (previousReplyId == null) (s.bond + 1).coerceAtMost(100) else s.bond,
                            interactionPhase = if (eligible) InteractionPhase.PLANNING else InteractionPhase.IDLE)
                        commit(next)
                        if (eligible) {
                            if (!demo) lastCloudAt = time
                            return@withLock PendingStory(requestId, revision, storyContext(next,emotion), demo)
                        }
                    }
                    is DialogueResult.Unavailable -> commit(s.copy(busy = false, activeRequestId = null, emotion = Emotion.CALM, interactionPhase = InteractionPhase.IDLE, notice = when (result.reason) {
                        Availability.NOT_CONFIGURED -> Notice.NOT_CONFIGURED
                        Availability.DOWNLOADABLE -> Notice.DOWNLOADABLE
                        Availability.DOWNLOADING -> Notice.DOWNLOADING
                        Availability.UNAVAILABLE -> Notice.LOCAL_UNAVAILABLE
                        else -> Notice.FAILED
                    }))
                }
            } catch (c: CancellationException) { throw c }
            catch (_: Exception) { mutable.value = invalidated(s, s.data).copy(loaded = false, notice = Notice.FAILED) }
            null
    }

    private fun DialogueResult.Generated.toMessage(turn: Long, context: DialogueContext): Message {
        val suppliedIds = if (provider == Provider.ON_DEVICE && memorySourceIds.isNotEmpty()) {
            val allowedIds = context.memories.mapTo(mutableSetOf(), Memory::id)
            memorySourceIds.asSequence().filter { it in allowedIds }.distinct()
                .take(DialoguePrompt.MAX_MEMORY_RECORDS).toList()
        } else emptyList()
        return Message(UUID.randomUUID().toString(), turn, Role.MIRA, text.take(3000), provider, suppliedIds)
    }

    private fun current(story: PendingStory): Boolean {
        val s = mutable.value
        return s.loaded && s.activeRequestId == story.requestId && s.data.revision == story.revision && s.data.nextEventSequence == story.context.sequence &&
            s.demo == story.demo && (story.source != StorySource.CLOUD || (cloudBuildEnabled && s.data.consent.cloudStory)) &&
            (if (s.directorPreferences.enabled) story.context.director != null && story.context.director == directorContext(s, story.context.trigger) else story.context.director == null) &&
            (!story.requiresUsage || (s.data.consent.appUsage && s.usageAccess && usageGranted()))
    }
    private suspend fun finishStoryWithoutEffect(story: PendingStory) = lock.withLock {
        val s = mutable.value
        // OS permission can change without a consent revision. Release only our own request.
        if (s.activeRequestId != story.requestId) return@withLock
        try { commit(s.copy(busy = false, activeRequestId = null, effect = null, emotion = Emotion.CALM, interactionPhase = InteractionPhase.IDLE,
            usageAccess = s.usageAccess && (!story.requiresUsage || usageGranted()))) }
        catch (c: CancellationException) { throw c }
        catch (_: Exception) { mutable.value = invalidated(s, s.data).copy(loaded = false, notice = Notice.FAILED) }
    }
    private suspend fun runIntegratedStory(story: PendingStory, userText: String) {
        // Permission/revision may have changed during the preceding disk write.
        if (!lock.withLock { current(story) }) { finishStoryWithoutEffect(story); return }
        val proposal = try {
            // Presentation pacing for demo scenes only.
            if (story.demo) delay(650)
            when (story.source) {
                StorySource.LOCAL_RULES, StorySource.SCRIPTED_DEMO ->
                    if (story.context.director != null) ScriptedScenePlanner.propose(story.context)
                    else StoryProposal(EventType.JEALOUS_GLITCH, 2400, story.context.intensity)
                StorySource.CLOUD -> withTimeoutOrNull(15_000) { planner?.propose(story.context) }
            }
        } catch (c: CancellationException) { throw c }
        catch (_: Exception) { null }
        if (proposal == null) { finishStoryWithoutEffect(story); return }
        val event = EventEnvelope(UUID.randomUUID().toString(), proposal, story.revision, story.context.sequence,
            story.source, story.context.trigger, story.context.director)
        val context = lock.withLock {
            if (!current(story)) return@withLock null
            val s = mutable.value
            // The same validator runs before generation and again before execution. Busy is
            // owned by this request; external/manual events still cannot run while busy.
            if (!HorrorEventValidator().validate(event, s.copy(busy = false), consumedEvents, lastEventAt, now())) return@withLock null
            try { commit(s.copy(interactionPhase = InteractionPhase.REACTING, emotion = Emotion.JEALOUS)) }
            catch (c: CancellationException) { throw c }
            catch (_: Exception) { mutable.value = invalidated(s, s.data).copy(loaded = false, notice = Notice.FAILED); return@withLock null }
            val recent = s.data.messages.asReversed().asSequence().filter { it.role != Role.MEMORY_SOURCE }.take(8).toList().asReversed()
            DialogueContext(s.data.stage, s.data.language, recent,
                if (story.requiresUsage) emptyList() else MemoryRetrieval.search(s.data, userText, limit = 8), story.demo,
                if (story.requiresUsage) DialogueCue.APP_USAGE_REACTION else DialogueCue.JEALOUS_REACTION)
        }
        if (context == null) { finishStoryWithoutEffect(story); return }
        val reaction = try { withTimeoutOrNull(30_000) { engine.reply(context) } }
        catch (c: CancellationException) { throw c }
        catch (_: Exception) { null }
        if (reaction !is DialogueResult.Generated || reaction.text.isBlank() || (reaction.provider == Provider.SCRIPTED_DEMO) != story.demo) {
            finishStoryWithoutEffect(story); return
        }
        lock.withLock {
            if (!current(story)) return@withLock
            val s = mutable.value
            if (!HorrorEventValidator().validate(event, s.copy(busy = false), consumedEvents, lastEventAt, now())) return@withLock
            val candidate = reaction.toMessage(s.data.nextTurn, context)
            val previous = s.data.messages.lastOrNull { it.role == Role.MIRA }
            // Only a chat-triggered scene has an ordinary reply in this same interaction.
            val repeated = !story.requiresUsage && previous != null &&
                comparableReply(previous.text) == comparableReply(candidate.text)
            val message = if (repeated) requireNotNull(previous) else candidate
            // Bind the display-only echo to this accepted private reaction, never a prior reply.
            val memoryEchoReplyId = message.id.takeIf { !repeated && !story.requiresUsage && message.memorySourceIds.isNotEmpty() }
            try {
                val records = if (repeated) s.data else s.data.copy(messages = s.data.messages + message, nextTurn = s.data.nextTurn + 1)
                val next = s.copy(data = records.copy(nextEventSequence = records.nextEventSequence + 1),
                    busy = false, activeRequestId = null, interactionPhase = InteractionPhase.IDLE, emotion = Emotion.JEALOUS,
                    effect = ActiveEffect(event, message.id, memoryEchoReplyId))
                if (story.requiresUsage) {
                    // Do not publish the reaction until permission is rechecked after IO.
                    persist(next.data)
                    if (!current(story)) {
                        withContext(NonCancellable) { commit(invalidated(s, s.data).copy(usageAccess = false, notice = Notice.CANCELLED)) }
                        return@withLock
                    }
                    mutable.value = next
                } else commit(next)
                consumedEvents += event.id; lastEventAt = now()
            } catch (c: CancellationException) { throw c }
            catch (_: Exception) { mutable.value = invalidated(s, s.data).copy(loaded = false, notice = Notice.FAILED) }
        }
        // A proposal can expire while the private model is working. Release the request even
        // when final validation rejects it; keep the already accepted normal reply intact.
        finishStoryWithoutEffect(story)
    }
    private fun comparableReply(text: String) = text.trim().trimEnd('.', '!', '?', '…', '。', '！', '？')
        .trimEnd().lowercase().replace(Regex("""\s+"""), " ")

    private suspend fun finishCancelled(id: String) = lock.withLock {
        val current = mutable.value
        if (current.activeRequestId != id) return@withLock
        val cancelled = invalidated(current, current.data).copy(notice = Notice.CANCELLED)
        try {
            // A disk commit may finish before cancellation resumes its caller. Restore the
            // last accepted snapshot too, so a cancelled reply cannot reappear after restart.
            commit(cancelled)
        } catch (_: Exception) {
            mutable.value = cancelled.copy(loaded = false, notice = Notice.FAILED)
        }
    }
    private suspend fun acceptEventLocked(proposal: StoryProposal): Boolean {
        val s = mutable.value
        val target = s.data.messages.lastOrNull { it.role == Role.MIRA } ?: return false
        val envelope = EventEnvelope(UUID.randomUUID().toString(), proposal, s.data.revision, s.data.nextEventSequence, StorySource.CLOUD, director = directorContext(s))
        if (!HorrorEventValidator().validate(envelope, s.copy(busy = false), consumedEvents, lastEventAt, now())) return false
        // Persist the consumed sequence before displaying; active effects are never persisted/replayed.
        commit(s.copy(data = s.data.copy(nextEventSequence = s.data.nextEventSequence + 1), effect = ActiveEffect(envelope, target.id)))
        consumedEvents += envelope.id; lastEventAt = now()
        return true
    }
    suspend fun stopEffect(id: String? = null, completed: Boolean = false) = lock.withLock {
        val s = mutable.value
        if (id == null || s.effect?.envelope?.id == id) {
            mutable.value = s.recordEndedScene(interrupted = !completed).copy(effect = null, emotion = Emotion.CALM)
        }
    }
    suspend fun requestCloudStory() {
        val ticket = lock.withLock {
            val s = mutable.value
            val time = now()
            if (!s.loaded || s.demo || !cloudBuildEnabled || planner == null || !s.data.consent.cloudStory) { mutable.value = s.copy(notice = Notice.CLOUD_DISABLED); return }
            if (s.busy || !s.data.consent.horror || s.data.stage != Stage.OBSESSION || s.data.intensity == 0 || !canPlan(s) || s.effect != null ||
                s.data.messages.none { it.role == Role.MIRA } ||
                (lastEventAt != null && (time < lastEventAt!! || time - lastEventAt!! < 15_000)) || (lastCloudAt != null && time - lastCloudAt!! < 60_000)) return
            val request = PendingStory(UUID.randomUUID().toString(), s.data.revision, storyContext(s, s.emotion), demo = false)
            lastCloudAt = time
            mutable.value = s.copy(busy = true, activeRequestId = request.requestId,
                interactionPhase = InteractionPhase.PLANNING, notice = Notice.READY)
            request
        }
        try {
            val proposal = withTimeoutOrNull(15_000) { planner!!.propose(ticket.context) }
            lock.withLock {
                if (proposal != null && current(ticket)) acceptEventLocked(proposal)
            }
        } catch (c: CancellationException) {
            throw c
        } catch (_: Exception) {
            lock.withLock {
                val s = mutable.value
                if (s.activeRequestId == ticket.requestId) mutable.value = s.copy(notice = Notice.FAILED)
            }
        } finally {
            withContext(NonCancellable) {
                lock.withLock {
                    val s = mutable.value
                    if (s.activeRequestId == ticket.requestId) {
                        mutable.value = s.copy(busy = false, activeRequestId = null, interactionPhase = InteractionPhase.IDLE)
                    }
                }
            }
        }
    }
}
