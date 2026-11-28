package com.aislebyte.mira

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aislebyte.core.*
import com.aislebyte.mira.appearance.FontChoice
import com.aislebyte.mira.appearance.EditorTheme
import com.aislebyte.mira.appearance.AppearanceStyle
import com.aislebyte.mira.avatar.*
import com.aislebyte.mira.ai.AiAvailabilityMonitor
import com.aislebyte.mira.horror.*
import com.aislebyte.mira.shortcut.*
import android.os.SystemClock
import com.aislebyte.mira.usage.UsageRefreshQueue
import com.aislebyte.mira.ui.ChatAttachment
import com.aislebyte.mira.ui.requestedTerminalLanguage
import com.aislebyte.mira.ui.PersonPhotoCleanupState
import com.aislebyte.mira.ui.DuplicatePhotoState
import com.aislebyte.mira.photos.isPersonalBreakupDisclosure
import com.aislebyte.mira.ui.ScreenshotRedactionState
import com.aislebyte.mira.voice.*
import com.aislebyte.mira.rooms.DEFAULT_ROOM
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class MiraViewModel @JvmOverloads constructor(
    application: Application,
    room: String = DEFAULT_ROOM,
    sharedAvatar: AvatarController? = null,
    private val session: ChatSession = (application as MiraApplication).newSession(room),
) : AndroidViewModel(application) {
    private val app = application as MiraApplication
    val state = session.state
    internal val diagnosticsEngine get() = app.localEngine
    internal val chatDraft = mutableStateOf("")
    internal fun updateSceneDrafting(value: Boolean?) = session.updateSceneDrafting(value)
    internal val greetingDraft = mutableStateOf("")
    internal val needsGreeting = mutableStateOf(app.applicationLanguage() == null)
    internal val languageSweep = androidx.compose.runtime.mutableIntStateOf(0)
    internal val greetingPending = mutableStateOf(false)

    internal fun acceptGreeting(language: Language, submit: Boolean) {
        if (!needsGreeting.value || greetingPending.value || !state.value.acceptsChatMessage) return
        val draft = greetingDraft.value
        val greeting = draft.trim()
        greetingPending.value = true
        chatScope.launch {
            try {
                if (state.value.data.language != language) session.setLanguage(language)
                if (!state.value.loaded || state.value.data.language != language) return@launch
                fun finish() {
                    app.rememberApplicationLanguage(language)
                    needsGreeting.value = false
                    greetingDraft.value = ""
                    languageSweep.intValue++
                }
                if (!submit) {
                    chatDraft.value = draft
                    finish()
                } else if (requestedTerminalLanguage(greeting) != null || greeting.isEmpty()) {
                    finish()
                } else {
                    session.send(greeting, onAccepted = ::finish)
                }
            } finally {
                greetingPending.value = false
            }
        }
    }
    // Pending attachments and photo editing state survive Activity recreation in memory only.
    internal val chatAttachment = mutableStateOf<ChatAttachment?>(null)
    internal val chatRedaction = mutableStateOf<ScreenshotRedactionState?>(null)
    internal val settingsRedaction = mutableStateOf<ScreenshotRedactionState?>(null)
    internal val captureLibrary get() = app.captureLibrary
    // Null closes the panel; an empty query opens the library without searching.
    internal val gameTheme = mutableStateOf<String?>(null)
    internal val photoQuizOpen = mutableStateOf(false)
    internal var photoQuizProgress = com.aislebyte.mira.ui.PhotoQuizProgress()
        private set
    internal fun openPhotoQuiz(count: String) {
        closePhotoQuiz()
        photoQuizProgress = com.aislebyte.mira.ui.PhotoQuizProgress(count)
        photoQuizOpen.value = true
    }
    internal fun closePhotoQuiz() {
        photoQuizOpen.value = false
        photoQuizProgress.preparation?.cancel()
        photoQuizProgress = com.aislebyte.mira.ui.PhotoQuizProgress()
    }
    internal val relayEditor = mutableStateOf<com.aislebyte.mira.sharing.RelayEditor?>(null)
    internal val captureQuestion = mutableStateOf<String?>(null)
    internal val duplicatePhotos = mutableStateOf<DuplicatePhotoState?>(null)
    internal val personPhotoCleanup = mutableStateOf<PersonPhotoCleanupState?>(null)
    internal val breakupPhotoOffer = mutableStateOf(false)
    private var foreground = false
    private var parked = false
    private var monitoringOutside = false
    private val horrorOptionsState = MutableStateFlow(HorrorOptions())
    internal val cloudSceneInterval = app.cloudSpacing.minutes
    internal fun setCloudSceneInterval(minutes: Int) = app.cloudSpacing.setMinutes(minutes)
    val horrorOptions = horrorOptionsState.asStateFlow()
    private val noticePermissionState = MutableStateFlow(app.horrorNotices.canPost())
    val noticePermission = noticePermissionState.asStateFlow()
    val horrorNoticeFailed = app.horrorNotices.failed
    private var lastNoticeSituation = NoticeSituation.CHECK_IN
    private var lastSceneAt = Long.MIN_VALUE
    private var lastSceneId: String? = null
    private data class ExitSelection(val id: String, val sequence: Long, val revision: Revision,
        val turn: Long, val time: Long, val outlets: Set<SceneOutlet> = emptySet())
    private var directedExit: ExitSelection? = null
    private var usageNoticeOptOut = false
    private fun syncHorrorNotices() {
        val s = state.value
        val permitted = app.horrorNotices.canPost()
        if (horrorOptionsState.value.outsideFace && !app.horrorNotices.canOverlay()) {
            horrorOptionsState.value = horrorOptionsState.value.copy(outsideFace = false)
        }
        noticePermissionState.value = permitted
        val usageAllowed = !usageNoticeOptOut && s.data.consent.appUsage && app.usageReader.hasAccess()
        if (!usageAllowed && lastNoticeSituation == NoticeSituation.USAGE_ECHO) {
            lastNoticeSituation = NoticeSituation.CHECK_IN
            lastSceneAt = Long.MIN_VALUE
        }
        app.horrorNotices.sync(NoticeGate(s.loaded, s.data.stage, s.data.consent.horror, s.data.intensity,
            horrorOptionsState.value.outsideNotifications, permitted, s.data.messages.any { it.role == Role.MIRA },
            s.data.revision, s.data.language, appUsage = usageAllowed,
            overlayAllowed = horrorOptionsState.value.outsideFace && !directorReducedMotion,
            directed = horrorOptionsState.value.autoDirector && s.data.consent.cloudStory && !directorReducedMotion))
    }
    private var directorReducedMotion = true // Fail closed until the screen reports user and OS settings.
    private fun syncDirectorPreferences() { viewModelScope.launch {
        val o = horrorOptionsState.value
        session.configureDirector(DirectorPreferences(o.autoDirector,o.unicode,o.atmosphere,o.closeUp,directorReducedMotion,
            if (o.textStyle == HorrorTextStyle.VARIED) null else SceneStyle.valueOf(o.textStyle.name), sound = o.sound,
            outlets = buildSet {
                if (o.outsideNotifications && app.horrorNotices.canPost()) add(SceneOutlet.NOTICE)
                if (o.outsideFace && app.horrorNotices.canOverlay()) add(SceneOutlet.FACE)
                if (app.homeShortcut.state.value.let { it.allowed && it.pinned }) add(SceneOutlet.ICON)
            }))
    } }
    private fun discardExitSelection() { directedExit = directedExit?.copy(outlets = emptySet()) }
    fun updateDirectorMotion(reduced: Boolean) { if (reduced) discardExitSelection(); directorReducedMotion=reduced;syncDirectorPreferences();if (!parked) syncHorrorNotices();app.shortcutScope.launch { syncHomeShortcutGate() } }
    fun setAutoDirector(enabled: Boolean) { if (!enabled) discardExitSelection(); horrorOptionsState.value=horrorOptionsState.value.copy(autoDirector=enabled);syncDirectorPreferences();syncHorrorNotices() }
    fun setHorrorCloseUp(enabled: Boolean) { horrorOptionsState.value = horrorOptionsState.value.copy(closeUp = enabled);syncDirectorPreferences() }
    fun setHorrorUnicode(enabled: Boolean) { horrorOptionsState.value = horrorOptionsState.value.copy(unicode = enabled);syncDirectorPreferences() }
    fun setHorrorTextStyle(style: HorrorTextStyle) { horrorOptionsState.value = horrorOptionsState.value.copy(textStyle = style);syncDirectorPreferences() }
    fun setHorrorSound(enabled: Boolean) { horrorOptionsState.value = horrorOptionsState.value.copy(sound = enabled); syncDirectorPreferences() }
    fun setHorrorAtmosphere(enabled: Boolean) { horrorOptionsState.value = horrorOptionsState.value.copy(atmosphere = enabled);syncDirectorPreferences() }
    fun setHorrorNotifications(enabled: Boolean) {
        if (!enabled) directedExit = directedExit?.let { it.copy(outlets = it.outlets - SceneOutlet.NOTICE) }
        horrorOptionsState.value = horrorOptionsState.value.copy(outsideNotifications = enabled && app.horrorNotices.canPost())
        syncHorrorNotices(); syncDirectorPreferences()
    }
    fun setOutsideFace(enabled: Boolean) {
        if (!enabled) directedExit = directedExit?.let { it.copy(outlets = it.outlets - SceneOutlet.FACE) }
        val data = state.value.data
        horrorOptionsState.value = horrorOptionsState.value.copy(outsideFace = enabled && state.value.loaded &&
            data.stage == Stage.OBSESSION && data.consent.horror && data.intensity > 0 && app.horrorNotices.canOverlay())
        syncHorrorNotices(); syncDirectorPreferences()
    }
    private fun stopExtraHorror() {
        discardExitSelection()
        app.shortcutScope.launch { app.homeShortcut.setAllowed(false) }
        horrorOptionsState.value = horrorOptionsState.value.copy(closeUp = false, outsideNotifications = false, outsideFace = false, atmosphere = false, autoDirector = false, sound = false)
        syncDirectorPreferences()
        syncHorrorNotices() // Revoke immediately, before any pending storage transaction.
    }
    private fun voiceEnvironment(): VoiceEnvironment {
        val s = state.value
        return VoiceEnvironment(foreground, s.loaded, s.busy || s.effect != null, s.data.revision, s.data.language)
    }
    private val voice = VoiceController(AndroidLocalSpeechInput(app), AndroidLocalSpeechOutput(app), viewModelScope,
        { AndroidMicrophoneAccess.canRecord(app) }, { it == voiceEnvironment() }, { id, text ->
            val s = state.value
            s.loaded && !s.busy && s.effect == null && s.data.messages.any { it.id == id && it.role == Role.MIRA && it.text == text }
        })
    val voiceState = voice.state
    private var voiceSendSerial = 0L
    private data class DeferredReplyRead(val messageId: String, val effectId: String, val serial: Long, val revision: Revision)
    private var deferredReplyRead: DeferredReplyRead? = null
    private fun invalidateAutoRead() {
        voiceSendSerial++
        deferredReplyRead = null
    }
    fun setVoiceEnabled(enabled: Boolean) { if (!enabled) invalidateAutoRead(); voice.sync(voiceEnvironment()); voice.setEnabled(enabled) }
    fun setVoiceAutoRead(enabled: Boolean) {
        if (!enabled) {
            invalidateAutoRead()
            if (voiceState.value.autoRead && voiceState.value.speakingMessageId != null) voice.stop()
        }
        voice.setAutoRead(enabled)
    }
    fun refreshVoice() { voice.sync(voiceEnvironment()); voice.refresh() }
    fun ensureVoiceReadiness() { voice.ensureReadiness() }
    fun listen() { voice.sync(voiceEnvironment()); voice.listen() }
    fun stopVoice() { invalidateAutoRead(); voice.stop() }
    fun takeVoiceTranscript(draft: String): String? { voice.sync(voiceEnvironment()); return voice.takeTranscript(draft) }
    fun readMessage(id: String) {
        voice.sync(voiceEnvironment())
        val data = state.value.data
        data.messages.firstOrNull { it.id == id && it.role == Role.MIRA }?.let { voice.speak(it.id, it.text) }
    }
    private val usageRefresh = UsageRefreshQueue(viewModelScope) { performUsageCheck() }
    private val usageMonitor = app.newUsageMonitor(room) { foreground && canInspectUsage() && app.usageReader.hasAccess() }
    private val usageError = MutableStateFlow(false)
    val usageReadFailed = usageError.asStateFlow()
    private fun canInspectUsage(): Boolean {
        val s = state.value
        return s.loaded && s.data.consent.appUsage && s.data.stage == Stage.OBSESSION && s.data.consent.horror && s.data.intensity > 0 &&
            !s.busy && s.effect == null && (s.demo || availability.value == Availability.AVAILABLE)
    }
    fun onForeground() {
        if (!foreground) directedExit = null
        monitoringOutside = false
        parked = false
        foreground = true
        app.shortcutScope.launch { syncHomeShortcutGate(); app.homeShortcut.refresh(); syncDirectorPreferences() }
        app.horrorNotices.enter()
        syncHorrorNotices(); syncDirectorPreferences()
        voice.sync(voiceEnvironment())
        app.applicationLanguage()?.let { if (state.value.loaded && state.value.data.language != it) setLanguage(it) }
        refreshAvailability()
        checkAiUsage()
    }
    internal suspend fun parkRoom() {
        monitoringOutside = false
        parked = true
        foreground = false
        stopVoice()
        chatScope.cancel()
        chatScope = newChatScope()
        pendingDrafts.clear()
        cloud?.cancel()
        download?.cancel()
        usageRefresh.cancel()
        avatarActions.activeJob?.cancel()
        avatarController.cancel()
        dismissExpressionOffer()
        chatAttachment.value = null
        chatRedaction.value = null
        settingsRedaction.value = null
        clearPhotoCleanup()
        if (state.value.busy || state.value.effect != null) session.cancel()
        app.horrorNotices.enter()
        app.homeShortcut.setAllowed(false)
    }
    fun onBackground() { if (foreground) {
        state.value.effect?.envelope?.takeIf { it.proposal.scene?.outlets != null }?.let {
            directedExit = ExitSelection(it.id, it.sequence, it.revision.copy(generation = 0), state.value.data.nextTurn, SystemClock.elapsedRealtime())
        }
        if (state.value.effect?.envelope?.trigger == EventTrigger.CHAT) {
            lastNoticeSituation = NoticeSituation.JEALOUS_ECHO; lastSceneAt = SystemClock.elapsedRealtime()
        }
        foreground = false; cancelWork(preserveCompletedAvatar = true)
    } }
    fun onStopped(allowReminder: Boolean) {
        monitoringOutside = allowReminder && !parked
        onBackground(); syncHorrorNotices()
        if (!monitoringOutside) { app.horrorNotices.enter(); return }
        val now = SystemClock.elapsedRealtime()
        val situation = if (lastSceneAt >= 0 && now >= lastSceneAt && now - lastSceneAt <= 300_000) lastNoticeSituation else NoticeSituation.CHECK_IN
        val data = state.value.data
        val selection = directedExit
        directedExit = null
        val outlets = selection?.let {
            if (now - it.time in 0L..300_000L && it.turn == data.nextTurn &&
                it.sequence == data.nextEventSequence - 1 && it.revision == data.revision.copy(generation = 0))
                it.outlets else emptySet()
        }
        val portrait = avatarState.value
        val later = java.time.LocalTime.now().plusHours(2)
        val notice = if (situation == NoticeSituation.CHECK_IN && horrorOptionsState.value.outsideNotifications &&
            !horrorOptionsState.value.outsideFace && later.hour in 0..4) NoticeSituation.LATE_CHECK_IN else situation
        app.horrorNotices.leave(notice, portrait.active, portrait.expressions[AvatarExpression.HORROR_NEUTRAL], outlets)
    }
    fun usageSettingsFailed() { usageError.value = true }
    fun checkAiUsage() {
        if (!foreground || !state.value.loaded) return
        usageRefresh.request()
    }
    private suspend fun performUsageCheck() {
        if (!foreground || !state.value.loaded) return
        try {
            val access = app.usageReader.hasAccess()
            session.setUsageAccess(access)
            val revision = state.value.data.revision
            val signal = usageMonitor.poll(state.value.data.consent.appUsage, access, canInspectUsage())
            usageError.value = false
            if (signal != null && foreground && state.value.data.revision == revision && app.usageReader.hasAccess()) session.onAiUsage(signal)
        } catch (c: CancellationException) { throw c }
        catch (_: Exception) { usageError.value = true; session.setUsageAccess(false) }
    }
    val appearance = app.appearanceStore.state
    internal val avatarController = sharedAvatar ?: app.newAvatarController()
    val avatarState = avatarController.state
    val homeShortcutState = app.homeShortcut.state
    fun pinHomeShortcut() { app.shortcutScope.launch { app.homeShortcut.pin() } }
    fun restoreHomeShortcut() { app.shortcutScope.launch { app.homeShortcut.restore() } }
    fun setHomeShortcutHorror(allowed:Boolean) { app.shortcutScope.launch { app.homeShortcut.setAllowed(allowed); syncDirectorPreferences() } }
    fun previewHomeShortcutHorror() { app.shortcutScope.launch { syncHomeShortcutGate();app.homeShortcut.preview() } }
    private suspend fun syncHomeShortcutGate() {
        if (!foreground) return
        val current=state.value
        app.homeShortcut.setGate(HomeShortcutGate(current.loaded,current.data.stage,current.data.consent.horror,
            current.data.intensity,directorReducedMotion,current.data.revision.copy(generation=0)))
    }
    private val avatarActions = AvatarActions(avatarController, viewModelScope)
    val avatarCloudAvailable get() = avatarActions.avatarCloudAvailable
    val avatarExpressionsAvailable get() = avatarActions.avatarExpressionsAvailable
    val expressionOffer = avatarActions.expressionOffer
    fun dismissExpressionOffer() = avatarActions.dismissExpressionOffer()
    internal fun importAvatar(photo: LocalAvatarPreview) = avatarActions.importAvatar(photo)
    fun generateAvatarExpressions(reference: AvatarImage, targets: List<AvatarExpression>) = avatarActions.generateAvatarExpressions(reference, targets)
    fun prepareDirectedPortrait(reference: AvatarImage) = avatarActions.prepareDirectedPortrait(reference)
    fun setAvatarConsent(allowed: Boolean) = avatarActions.setAvatarConsent(allowed)
    fun generateAvatar(request: AvatarRequest) = avatarActions.generateAvatar(request)
    fun updateAvatarPreferences(preferences: AvatarPreferences) = avatarActions.updateAvatarPreferences(preferences)
    fun setAvatarQuestionStep(step: Int) = avatarActions.setAvatarQuestionStep(step)
    fun generateAvatarCandidates(preferences: AvatarPreferences) = avatarActions.generateAvatarCandidates(preferences)
    fun selectAvatarCandidate(index: Int) = avatarActions.selectAvatarCandidate(index)
    fun skipAvatarOnboarding() = avatarActions.skipAvatarOnboarding()
    fun retryAvatarLoad() = avatarActions.retryAvatarLoad()
    fun applyAvatar() = avatarActions.applyAvatar()
    fun resetAvatar() = avatarActions.resetAvatar()
    fun cancelAvatar() = avatarActions.cancelAvatar()
    private val appearanceErrorState = MutableStateFlow(false)
    val appearanceSaveFailed = appearanceErrorState.asStateFlow()
    private fun appearanceChange(action: suspend () -> Unit) { viewModelScope.launch {
        try { action(); appearanceErrorState.value = false }
        catch (c: CancellationException) { throw c }
        catch (_: Exception) { appearanceErrorState.value = true }
    } }
    fun setReduceMotion(reduce: Boolean) = appearanceChange { app.appearanceStore.setReduceMotion(reduce) }
    fun setFont(font: FontChoice) = appearanceChange { app.appearanceStore.setFont(font) }
    fun setEditorTheme(theme: EditorTheme?) = appearanceChange { app.appearanceStore.setEditorTheme(theme) }
    fun setTerminalChat(enabled: Boolean) = appearanceChange { app.appearanceStore.setTerminalChat(enabled) }
    fun setAppearanceStyle(style: AppearanceStyle) = appearanceChange { app.appearanceStore.setStyle(style) }
    fun setFontSize(percent: Int) = appearanceChange { app.appearanceStore.setSize(percent) }
    fun adjustFontSize(delta: Int) = appearanceChange { app.appearanceStore.adjustSize(delta) }
    fun setBackground(hex: String) = appearanceChange { check(app.appearanceStore.setBackground(hex)) }
    fun resetAppearance() = appearanceChange { app.appearanceStore.reset() }
    private val aiAvailability = AiAvailabilityMonitor(viewModelScope) { app.localEngine.status() }
    val availability = aiAvailability.state
    val availabilityChecking = aiAvailability.checking
    private fun newChatScope() = CoroutineScope(viewModelScope.coroutineContext + SupervisorJob(viewModelScope.coroutineContext.job))
    private var chatScope = newChatScope()
    private val pendingDrafts = mutableMapOf<String, String>()
    private var cloud: Job? = null
    private var download: Job? = null
    init { retryOpen(); refreshAvailability(); viewModelScope.launch { avatarController.initialize() }; viewModelScope.launch { state.collect { s ->
        voice.sync(voiceEnvironment())
        if (!foreground) {
            if (monitoringOutside) syncHorrorNotices()
            return@collect
        }
        syncHomeShortcutGate()
        s.effect?.envelope?.let { event -> if (event.id != lastSceneId) {
            lastSceneId = event.id; lastSceneAt = SystemClock.elapsedRealtime()
            directedExit = event.proposal.scene?.outlets?.let {
                ExitSelection(event.id, event.sequence, event.revision.copy(generation = 0), s.data.nextTurn, lastSceneAt)
            }
            lastNoticeSituation = if (event.trigger == EventTrigger.APP_USAGE) NoticeSituation.USAGE_ECHO else NoticeSituation.JEALOUS_ECHO
        } }
        s.effect?.envelope?.takeIf { it.id == state.value.effect?.envelope?.id }?.let { app.homeShortcut.scene(it) }
        syncHorrorNotices()
    } };viewModelScope.launch {
        var initialized=false
        var previous:AvatarImage?=null
        avatarState.collect { avatar ->
            if(foreground && avatar.loaded && (!initialized || previous!==avatar.active)) {
                val changed=initialized && previous!==avatar.active
                initialized=true;previous=avatar.active;app.homeShortcut.refresh(avatarChanged=changed)
            }
        }
    } }
    fun retryOpen() { viewModelScope.launch { session.initialize() } }
    fun refreshAvailability() { if (!state.value.busy && download?.isActive != true) aiAvailability.refresh() }
    fun send(text: String, onAccepted: () -> Unit = {}) {
        if (text in pendingDrafts) return
        val requestId = java.util.UUID.randomUUID().toString()
        pendingDrafts[text] = requestId
        voice.stop()
        invalidateAutoRead()
        val serial = voiceSendSerial
        chatScope.launch {
            try {
                session.send(text, requestId) {
                    pendingDrafts.remove(text, requestId)
                    if (foreground) breakupPhotoOffer.value = isPersonalBreakupDisclosure(text)
                    onAccepted()
                }
                refreshAvailability()
                if (serial != voiceSendSerial || !foreground || !voiceState.value.autoRead) return@launch
                val s = state.value
                val user = s.data.messages.firstOrNull { it.id == requestId && it.role == Role.USER } ?: return@launch
                val reply = s.data.messages.lastOrNull { it.role == Role.MIRA && it.turn == user.turn } ?: return@launch
                val effect = s.effect
                if (effect == null) readMessage(reply.id)
                else {
                    deferredReplyRead = DeferredReplyRead(reply.id, effect.envelope.id, serial, s.data.revision)
                }
            } finally {
                pendingDrafts.remove(text, requestId)
            }
        }
    }
    fun retryReply(target: ReplyRetryTarget) {
        if (state.value.replyRetryTarget != target) return
        stopVoice()
        val serial = voiceSendSerial
        chatScope.launch {
            session.retryLastReply(target.userId, target.previousReplyId)
            refreshAvailability()
            if (serial != voiceSendSerial || !foreground || !voiceState.value.autoRead) return@launch
            val updated = state.value.replyRetryTarget?.takeIf { it.userId == target.userId }
            updated?.previousReplyId?.takeIf { it != target.previousReplyId }?.let(::readMessage)
        }
    }

    fun cancel() { restoreHomeShortcut();cancelWork(preserveCompletedAvatar = false) }
    private fun cancelWork(preserveCompletedAvatar: Boolean) {
        stopVoice()
        chatScope.cancel()
        chatScope = newChatScope()
        pendingDrafts.clear()
        cloud?.cancel(); download?.cancel(); usageRefresh.cancel()
        if(preserveCompletedAvatar) {
            val previousAvatarJob=avatarActions.activeJob
            // Invalidate first, so cancellation cleanup cannot erase already completed portraits.
            viewModelScope.launch { avatarController.cancel(preserveCompleted=true);previousAvatarJob?.cancel() }
        } else cancelAvatar()
        viewModelScope.launch { session.cancel() }
    }
    fun setChatMode(mode: ChatMode) {
        stopVoice()
        if (mode == ChatMode.NORMAL) stopExtraHorror()
        viewModelScope.launch { session.setChatMode(mode) }
    }
    fun setStage(stage: Stage) { stopVoice(); if (stage != Stage.OBSESSION) stopExtraHorror(); viewModelScope.launch { session.setStage(stage) } }
    fun setConsent(scope: ConsentScope, allowed: Boolean) {
        restoreHomeShortcut()
        stopVoice()
        if (scope == ConsentScope.HORROR && !allowed) stopExtraHorror()
        if (scope == ConsentScope.APP_USAGE) {
            usageRefresh.cancel()
            usageNoticeOptOut = !allowed
            syncHorrorNotices()
        }
        viewModelScope.launch {
            session.updateConsent(scope, allowed)
            if (scope == ConsentScope.APP_USAGE && !allowed) try { usageMonitor.reset() }
            catch (c: CancellationException) { throw c }
            catch (_: Exception) { usageError.value = true }
        }
    }
    fun setLanguage(language: Language) {
        changeLanguage(language) {}
    }

    private val languageChanges = Mutex()

    internal fun changeLanguage(language: Language, onApplied: () -> Unit) {
        if (!state.value.loaded || BuildConfig.COMPETITION_ENGLISH && language != Language.EN) return
        viewModelScope.launch {
            languageChanges.withLock {
                val changed = state.value.data.language != language
                if (changed) {
                    stopVoice()
                    session.setLanguage(language)
                }
                if (state.value.loaded && state.value.data.language == language) {
                    app.rememberApplicationLanguage(language)
                    needsGreeting.value = false
                    if (changed) languageSweep.intValue++
                    onApplied()
                }
            }
        }
    }
    fun tryChatDemo(unanswered: ReplyRetryTarget?) {
        if (state.value.demo || state.value.busy || state.value.effect != null) return
        stopVoice()
        chatScope.launch {
            if (state.value.demo || state.value.replyRetryTarget != unanswered) return@launch
            session.setDemo(true)
            if (unanswered != null && unanswered.previousReplyId == null && state.value.demo)
                session.retryLastReply(unanswered.userId, null)
        }
    }

    fun setDemo(demo: Boolean) { stopVoice(); viewModelScope.launch { session.setDemo(demo) } }
    fun setIntensity(intensity: Int) { stopVoice(); if (intensity <= 0) stopExtraHorror(); viewModelScope.launch { session.setIntensity(intensity) } }
    private fun clearPhotoCleanup() {
        breakupPhotoOffer.value = false
        duplicatePhotos.value?.commit?.cancel()
        duplicatePhotos.value = null
        captureQuestion.value = null
        gameTheme.value = null
        closePhotoQuiz()
        relayEditor.value = null
        personPhotoCleanup.value?.work?.cancel()
        personPhotoCleanup.value = null
    }
    fun clear() { stopVoice(); stopExtraHorror(); usageRefresh.cancel(); clearPhotoCleanup(); viewModelScope.launch {
        session.clearConversation()
        try { usageMonitor.reset() } catch (c: CancellationException) { throw c } catch (_: Exception) { usageError.value = true }
    } }
    fun remember(id: String) { stopVoice(); viewModelScope.launch { session.remember(id) } }
    fun deleteMemory(id: String) { stopVoice(); viewModelScope.launch { session.deleteMemory(id) } }
    suspend fun correctMemory(id: String, text: String): Boolean { stopVoice(); return session.correctMemory(id, text) }
    fun stopEffect(id: String? = null, completed: Boolean = false) {
        if (id == null) {
            discardExitSelection()
            restoreHomeShortcut()
            invalidateAutoRead()
        }
        viewModelScope.launch {
            val currentEffect = state.value.effect
            val currentEffectId = currentEffect?.envelope?.id
            if (currentEffectId != null && (id == null || id == currentEffectId)) {
                val pending = deferredReplyRead?.takeIf { it.effectId == currentEffectId }
                if (pending != null) deferredReplyRead = null
                session.stopEffect(id, completed)
                val event = currentEffect.envelope
                val outlets = event.proposal.scene?.outlets
                if (outlets != null && directedExit?.id == event.id) {
                    val stage = state.value
                    directedExit = directedExit?.copy(outlets = if (completed && foreground && stage.effect == null &&
                        stage.data.revision == event.revision && stage.data.nextEventSequence - 1 == event.sequence)
                        outlets else emptySet())
                }
                if (completed && pending != null && pending.serial == voiceSendSerial && foreground &&
                    voiceState.value.autoRead && state.value.data.revision == pending.revision && state.value.effect == null) {
                    readMessage(pending.messageId)
                }
            }
        }
    }
    fun requestCloud() {
        if (cloud?.isActive == true) return
        cloud = viewModelScope.launch { session.requestCloudStory() }
    }
    internal suspend fun suggestPhotoQuizRules() = app.photoQuizRuleDirector.propose()
    internal val cloudGamesConfigured get() = BuildConfig.GAME_CLOUD_ENABLED && app.firebaseReady

    internal suspend fun createCloudGame(brief: String, korean: Boolean, genre: PocketGenre?): PocketCreation? {
        if (!foreground) throw CancellationException()
        return app.cloudGameDesigner.create(brief, korean, genre)
    }

    internal suspend fun gameText(prompt: String): String {
        if (!foreground) throw CancellationException()
        return app.localEngine.gameText(prompt)
    }

    internal suspend fun suggestCaptureTerms(question: String): List<String> =
        if (foreground) app.localEngine.suggestCaptureTerms(question) else emptyList()

    internal suspend fun suggestPrivateTerms(source: String) =
        if (foreground) app.localEngine.suggestPrivateTerms(source) else null

    internal suspend fun suggestScreenshotRedactions(lines: List<String>): Set<Int>? =
        if (foreground) app.localEngine.suggestScreenshotRedactions(lines) else null

    val stableLocalModel get() = app.localEngine.stableSelected
    fun selectStableLocalModel(stable: Boolean) {
        if (state.value.busy || state.value.effect != null || download?.isActive == true || availabilityChecking.value) return
        viewModelScope.launch {
            app.localEngine.selectStable(stable)
            aiAvailability.refresh()
        }
    }

    fun downloadModel() {
        if (download?.isActive == true) return
        download = viewModelScope.launch {
            aiAvailability.beginDownload()
            try { withTimeout(120_000) { app.localEngine.download() }; aiAvailability.finishDownload(false) }
            catch (c: CancellationException) { aiAvailability.finishDownload(true); throw c }
            catch (_: Exception) { aiAvailability.finishDownload(true) }
        }
    }
    override fun onCleared() {
        if (!parked) {
            app.shortcutScope.launch { app.homeShortcut.setAllowed(false) }
            app.horrorNotices.enter()
        }
        voice.close()
        super.onCleared()
    }
}


