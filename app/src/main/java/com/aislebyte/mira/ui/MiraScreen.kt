package com.aislebyte.mira.ui

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.os.SystemClock
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.animation.core.*
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.aislebyte.mira.rooms.*
import com.aislebyte.mira.documents.ChooseLocalDocument
import com.aislebyte.mira.documents.SecureDocumentPanel
import com.aislebyte.mira.sharing.SharedKind
import com.aislebyte.mira.sharing.SharedMediaInbox
import com.aislebyte.mira.sharing.SharedMediaOfferDialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.aislebyte.core.*
import com.aislebyte.mira.BuildConfig
import com.aislebyte.mira.MiraViewModel
import com.aislebyte.mira.voice.VoicePhase
import com.aislebyte.mira.horror.HorrorEffectsPolicy
import com.aislebyte.mira.horror.HorrorVisualPolicy
import com.aislebyte.mira.horror.localMemoryEcho
import android.view.WindowManager
import com.aislebyte.mira.horror.HorrorVisualFrame
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import kotlin.math.sin

@Composable
internal fun MiraScreen(
    vm: MiraViewModel,
    rooms: ConversationRooms,
    navigation: RoomNavigationState,
    sharedMedia: SharedMediaInbox,
    sceneClock: () -> Long = SystemClock::elapsedRealtime,
    exit: () -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val availability by vm.availability.collectAsStateWithLifecycle()
    val checkingAi by vm.availabilityChecking.collectAsStateWithLifecycle()
    val appearance by vm.appearance.collectAsStateWithLifecycle()
    val portrait by vm.avatarState.collectAsStateWithLifecycle()
    val expressionOffer by vm.expressionOffer.collectAsStateWithLifecycle()
    val voice by vm.voiceState.collectAsStateWithLifecycle()
    val horrorOptions by vm.horrorOptions.collectAsStateWithLifecycle()
    val t = MiraCopy(state.data.language == Language.KO)
    val retryTarget = state.replyRetryTarget
    var input by vm.chatDraft
    var roomsOpen by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    val roomIndex = requireNotNull(navigation.index)
    val roomPosition = roomIndex.rooms.indexOfFirst { it.id == roomIndex.activeId }
    val room = roomIndex.rooms[roomPosition]
    val title = if (room.id == DEFAULT_ROOM && room.title == null) "MIRA" else roomLabel(room, roomPosition, t)
    var sourceReplyId by remember { mutableStateOf<String?>(null) }
    val selectedSources = sourceReplyId?.let { id ->
        state.data.messages.firstOrNull { it.id == id }?.let(state.data::memorySourcesFor)
    }.orEmpty()
    LaunchedEffect(selectedSources.isEmpty()) { if (selectedSources.isEmpty()) sourceReplyId = null }
    var attachment by vm.chatAttachment
    var redaction by vm.chatRedaction
    // Restore the dialog before Android delivers a pending picker or permission result.
    // The room still owns the live flag so clearing or parking it closes the quiz.
    var photoQuizOpen by rememberSaveable(saver = Saver<MutableState<Boolean>, Boolean>(
        save = { it.value }, restore = { open -> vm.photoQuizOpen.apply { value = open } },
    )) { vm.photoQuizOpen }
    var gameTheme by vm.gameTheme
    var captureQuestion by vm.captureQuestion
    var duplicatePhotos by vm.duplicatePhotos
    var personPhotos by vm.personPhotoCleanup
    var attachmentFeedback by remember { mutableStateOf<String?>(null) }
    val attachImage = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) {
            attachment = ChatAttachment.Photo(uri)
            attachmentFeedback = null
        }
    }
    val redactPhoto = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) {
            attachmentFeedback = null
            redaction = ScreenshotRedactionState(uri)
        }
    }
    val attachDocument = rememberLauncherForActivityResult(ChooseLocalDocument()) { uri ->
        if (uri != null) {
            attachment = ChatAttachment.Document(uri)
            attachmentFeedback = null
        }
    }
    var relayEditor by vm.relayEditor
    var settingsPages by rememberSaveable { mutableStateOf(emptyList<SettingsPage>()) }
    var focusedMemoryId by remember { mutableStateOf<String?>(null) }
    var secureDocumentOpen by remember { mutableStateOf(false) }
    var initialReviewDocument by remember { mutableStateOf<Uri?>(null) }
    var documentSession by remember { mutableIntStateOf(0) }
    var voiceSheetOpen by rememberSaveable { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    var confirmDelete by remember { mutableStateOf(false) }
    var settingSuggestions by remember { mutableStateOf<List<DeviceSetting>?>(null) }
    var playback by remember { mutableStateOf<Pair<String?,SceneMoment>>(null to SceneMoment()) }
    var signalLossOpacity by remember { mutableFloatStateOf(0f) }
    val moment = if (playback.first == state.effect?.envelope?.id) playback.second else SceneMoment()
    val systemAnimations = rememberSystemAnimationsEnabled()
    val reducedMotion = AvatarMotionPolicy.reduceMotion(appearance.reduceMotion, systemAnimations)
    LaunchedEffect(state.loaded,reducedMotion) { if (state.loaded) vm.updateDirectorMotion(reducedMotion) }
    val directedScene = state.effect?.envelope?.proposal?.scene != null
    val visiblePhase = if (state.effect != null && (!directedScene || horrorOptions.autoDirector)) moment.phase else EffectPhase.NORMAL
    val directedStep = if (directedScene && horrorOptions.autoDirector) moment.effect else null
    val horrorFrame = remember(state, visiblePhase, horrorOptions, reducedMotion, directedStep, moment.faceOnly) {
        HorrorVisualPolicy.frame(state, visiblePhase, horrorOptions.textStyle,
            horrorOptions.unicode, horrorOptions.atmosphere, reducedMotion, directedStep, moment.faceOnly)
    }
    val memoryEcho = remember(state, horrorFrame.textPhase) { localMemoryEcho(state, horrorFrame.textPhase) }
    val composed = state.effect?.envelope?.proposal?.scene?.delivery != null
    val avatarPhase = if (composed && horrorFrame.face == null && visiblePhase != EffectPhase.RECOVER) EffectPhase.NORMAL else visiblePhase
    val pauseFace = SceneFace.STARE.takeIf {
        voice.performancePause && !reducedMotion && state.effect == null && state.data.stage == Stage.OBSESSION &&
            state.data.consent.horror && state.data.intensity == 2
    }
    val avatar = AvatarMotionPolicy.present(state.interactionPhase, if (voice.phase == VoicePhase.LISTENING) Emotion.LISTENING else if (voice.phase == VoicePhase.RECOGNIZING) Emotion.THINKING else state.emotion, input.isNotBlank(),
        if (pauseFace != null) EffectPhase.FREEZE else avatarPhase, reducedMotion, horrorFrame.face ?: pauseFace,
        holdListening = horrorFrame.intrusion == SceneEffect.PORTRAIT_LAG)
    val keyboardVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val hostActivity = androidx.activity.compose.LocalActivity.current
    if (memoryEcho != null || attachment is ChatAttachment.Photo) {
        DisposableEffect(hostActivity) {
            val window = hostActivity?.window
            val flag = WindowManager.LayoutParams.FLAG_SECURE
            if (window != null && (window.attributes.flags and flag) == 0) {
                window.addFlags(flag)
                onDispose { window.clearFlags(flag) }
            } else onDispose {}
        }
    }
    DisposableEffect(lifecycle, hostActivity) {
        val observer = LifecycleEventObserver { _, event -> when (event) {
            Lifecycle.Event.ON_RESUME -> vm.onForeground()
            Lifecycle.Event.ON_PAUSE -> vm.onBackground()
            Lifecycle.Event.ON_STOP -> vm.onStopped(hostActivity?.let { !it.isFinishing && !it.isChangingConfigurations } == true)
            else -> Unit
        } }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    var closeUp by remember { mutableStateOf(false) }
    var lastCloseUpId by remember { mutableStateOf<String?>(null) }
    val showCloseUp = state.effect != null && (!directedScene || directedStep == SceneEffect.AVATAR_CLOSE_UP) && HorrorEffectsPolicy.closeUp(horrorOptions, state.data.stage,
        state.data.consent.horror, minOf(state.data.intensity, state.effect?.envelope?.proposal?.intensity ?: 0), visiblePhase, reducedMotion)
    LaunchedEffect(state.effect?.envelope?.id, showCloseUp) {
        closeUp = false
        val id = state.effect?.envelope?.id
        if (showCloseUp && id != null && id != lastCloseUpId) {
            lastCloseUpId = id
            try { closeUp = true; delay(220) } finally { closeUp = false }
        }
    }
    LaunchedEffect(state.loaded, availability, state.data.stage, state.data.consent.appUsage, state.data.consent.horror, state.data.consent.cloudStory, state.data.intensity, state.demo) {
        if (state.loaded) vm.checkAiUsage()
    }
    LaunchedEffect(state.effect?.envelope?.id) {
        val effect = state.effect
        signalLossOpacity = 0f
        playback = effect?.envelope?.id to SceneMoment()
        if (effect != null) {
            val duration = effect.envelope.proposal.durationMs
            val proposal = effect.envelope.proposal
            val timeline = effect.timeline
            val started = sceneClock()
            var completed = false
            try {
                var elapsed = 0L
                while (elapsed < duration) {
                    signalLossOpacity = HorrorVisualPolicy.signalLossOpacity(effect.envelope.proposal, elapsed)
                    val next = if (proposal.scene == null) SceneMoment(phase = HorrorDirector.phase(elapsed, duration))
                        else timeline?.at(elapsed) ?: SceneMoment()
                    playback = effect.envelope.id to next
                    // The monotonic scene clock owns beat boundaries. Yield between samples
                    // even when that clock is paused, without scheduling an endless Compose frame.
                    delay(minOf(16L, duration - elapsed))
                    elapsed = sceneClock() - started
                }
                completed = true
            } finally {
                signalLossOpacity = 0f
                playback = null to SceneMoment()
                vm.stopEffect(effect.envelope.id, completed)
            }
        }
    }
    val listState = rememberLazyListState()
    val pageSize = 30
    var visibleCount by rememberSaveable { mutableIntStateOf(pageSize) }
    var historyStartId by rememberSaveable { mutableStateOf<String?>(null) }
    val chatMessages = remember(state.data.messages) { state.data.messages.filterNot { it.role == Role.MEMORY_SOURCE } }
    val historyStart = remember(chatMessages, historyStartId) {
        historyStartId?.let { id -> chatMessages.indexOfFirst { it.id == id }.takeIf { it >= 0 } }
    }
    val firstMessage = historyStart ?: (chatMessages.size - visibleCount).coerceAtLeast(0)
    val messages = remember(chatMessages, firstMessage) { chatMessages.subList(firstMessage, chatMessages.size) }
    val visibleStartId by rememberUpdatedState(messages.firstOrNull()?.id)
    var jumpedMessageId by remember { mutableStateOf<String?>(null) }
    val destination = navigation.historyDestination?.takeIf { it.roomId == room.id }
    LaunchedEffect(destination, state.loaded) {
        if (!state.loaded || destination == null) return@LaunchedEffect
        val index = chatMessages.indexOfFirst { it.id == destination.messageId }
        if (state.data.consent.history && index >= 0) {
            val windowStart = (index - 2).coerceAtLeast(0)
            val atLatest = index == chatMessages.lastIndex
            historyStartId = if (atLatest) null else chatMessages[windowStart].id
            visibleCount = if (atLatest) pageSize else maxOf(pageSize, chatMessages.size - windowStart)
            jumpedMessageId = destination.messageId
        } else {
            attachmentFeedback = t("저장된 원문을 열 수 없어요.", "The saved message is no longer available.")
        }
        rooms.consumeSavedMessage(destination)
    }
    LaunchedEffect(jumpedMessageId, firstMessage) {
        val target = jumpedMessageId ?: return@LaunchedEffect
        val index = messages.indexOfFirst { it.id == target }
        if (index < 0) return@LaunchedEffect
        // A room switch can compose the old 30-row window before the expanded history is measured.
        snapshotFlow { listState.layoutInfo.totalItemsCount }.first { it >= messages.size }
        listState.scrollToItem(index)
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.any { it.key == target } }.first { it }
        delay(2400)
        jumpedMessageId = null
    }
    val historyScroll = remember(listState) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                // Freeze the displayed window when a direct gesture leaves the latest messages.
                if (source == NestedScrollSource.UserInput && consumed.y != 0f &&
                    listState.canScrollForward && historyStartId == null) {
                    historyStartId = visibleStartId
                }
                return Offset.Zero
            }
        }
    }
    fun hideComposerKeyboard() {
        keyboard?.hide()
        focus.clearFocus()
    }

    fun openSecureDocument(uri: Uri? = null) {
        hideComposerKeyboard()
        vm.stopVoice()
        initialReviewDocument = uri
        documentSession++
        secureDocumentOpen = true
    }

    fun pickAttachment(launch: () -> Unit) {
        hideComposerKeyboard()
        val failure = t("파일 선택기를 열 수 없어요.", "Couldn't open the file picker.")
        try {
            launch()
        } catch (_: ActivityNotFoundException) {
            attachmentFeedback = failure
        } catch (_: SecurityException) {
            attachmentFeedback = failure
        }
    }

    fun openPhotoQuiz(count: String = "5") {
        hideComposerKeyboard()
        vm.stopVoice()
        vm.openPhotoQuiz(count)
    }

    fun openCaptures(question: String) {
        hideComposerKeyboard()
        vm.stopVoice()
        captureQuestion = question
    }

    fun send() {
        if (!state.acceptsChatMessage) return
        val text = input
        val document = attachment as? ChatAttachment.Document
        val image = attachment as? ChatAttachment.Photo
        val requestedLanguage = if (attachment == null) requestedTerminalLanguage(text) else null
        if (requestedLanguage != null) {
            hideComposerKeyboard()
            if (BuildConfig.COMPETITION_ENGLISH && requestedLanguage != Language.EN) {
                attachmentFeedback = "This competition edition uses English."
            } else vm.changeLanguage(requestedLanguage) {
                if (input == text) input = ""
                attachmentFeedback = if (requestedLanguage == Language.KO) "이제 한국어로 대화해요." else "We’ll chat in English."
            }
            return
        }
        val quizCount = if (attachment == null) com.aislebyte.mira.photos.photoQuizCountInput(text) else null
        if (quizCount != null) {
            input = ""
            attachmentFeedback = null
            openPhotoQuiz(quizCount)
            return
        }
        if (attachment == null && com.aislebyte.core.isPocketGameRequest(text)) {
            hideComposerKeyboard()
            vm.stopVoice()
            input = ""
            attachmentFeedback = null
            gameTheme = text.trim()
            return
        }
        if (attachment == null && isCaptureQuestion(text)) {
            input = ""
            attachmentFeedback = null
            openCaptures(text)
            return
        }
        val tool = matchChatToolRequest(text, documentAttached = document != null)
        // A selected document never reaches dialogue, even when its request isn't recognized.
        if (document != null || image == null && tool == ChatToolRequest.DOCUMENT) {
            if (tool != ChatToolRequest.DOCUMENT) {
                attachmentFeedback = t(
                    "문서는 ‘요약해줘’ 또는 ‘민감정보 찾아줘’처럼 검토를 요청해 주세요.",
                    "For this document, ask for a review or to check for sensitive information.",
                )
                return
            }
            input = ""
            attachment = null
            attachmentFeedback = null
            openSecureDocument(document?.uri)
            return
        }
        if ((image != null && text.isBlank()) ||
            ((image != null || tool != ChatToolRequest.SHARE_FILTER) && isChatRedactionRequest(text, imageAttached = image != null))) {
            keyboard?.hide()
            focus.clearFocus()
            input = ""
            attachment = null
            attachmentFeedback = null
            redaction = ScreenshotRedactionState(image?.uri)
            return
        }
        if (image != null) {
            attachmentFeedback = t(
                "사진을 가리려면 ‘개인정보 가려줘’라고 입력하세요. 메시지만 보내려면 사진을 빼 주세요.",
                "Say ‘redact personal information’ to edit the photo. Remove it to send just the message.",
            )
            return
        }
        if (text.isBlank()) return
        if (tool == ChatToolRequest.DUPLICATE_PHOTOS) {
            hideComposerKeyboard()
            vm.stopVoice()
            input = ""
            attachmentFeedback = null
            duplicatePhotos = DuplicatePhotoState()
            return
        }
        val appSettings = when (tool) {
            ChatToolRequest.APP_SETTINGS -> SettingsPage.HOME
            ChatToolRequest.PRIVACY -> SettingsPage.PRIVACY
            ChatToolRequest.BRIEFING -> SettingsPage.BRIEFING
            ChatToolRequest.SHARE_FILTER -> SettingsPage.SHARE_FILTER
            ChatToolRequest.MEMORIES -> SettingsPage.MEMORIES
            ChatToolRequest.VOICE -> SettingsPage.VOICE
            ChatToolRequest.DIAGNOSTICS -> SettingsPage.DIAGNOSTICS
            ChatToolRequest.APPEARANCE -> SettingsPage.APPEARANCE
            ChatToolRequest.LANGUAGE -> SettingsPage.LANGUAGE
            ChatToolRequest.DUPLICATE_PHOTOS, ChatToolRequest.DOCUMENT, null -> null
        }
        if (appSettings != null) {
            hideComposerKeyboard()
            vm.stopVoice()
            input = ""
            settingsPages = if (appSettings == SettingsPage.HOME) listOf(SettingsPage.HOME)
                else listOf(SettingsPage.HOME, appSettings)
            return
        }
        val settingsRequest = DeviceSettingsHelp.match(text)
        if (settingsRequest != null) {
            keyboard?.hide()
            focus.clearFocus()
            input = ""
            settingSuggestions = settingsRequest
        } else {
            historyStartId = null
            vm.send(text) { if (input == text) input = "" }
        }
    }
    MiraTheme(appearance) {
        Box(Modifier.fillMaxSize()) {
        if (!portrait.loaded && portrait.notice != com.aislebyte.mira.avatar.AvatarNotice.STORAGE_FAILED) {
            Box(Modifier.fillMaxSize().background(MiraPalette.Ink), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else if (portrait.needsOnboarding && vm.needsGreeting.value && state.loaded) {
            TerminalGreeting(vm.greetingDraft.value, vm.greetingPending.value, { vm.greetingDraft.value = it }, vm::acceptGreeting)
        } else if (portrait.needsOnboarding && vm.needsGreeting.value) {
            Box(Modifier.fillMaxSize().background(MiraPalette.Ink), contentAlignment = Alignment.Center) {
                if (state.notice == Notice.FAILED) {
                    TextButton(onClick = vm::retryOpen) { Text("저장소 다시 열기 · Retry storage") }
                } else CircularProgressIndicator()
            }
        } else if (portrait.needsOnboarding) {
            AvatarQuestionnaireContent(portrait, vm.avatarCloudAvailable, t.ko, vm::updateAvatarPreferences, vm::setAvatarQuestionStep, vm::setAvatarConsent, vm::generateAvatarCandidates, vm::selectAvatarCandidate, vm::applyAvatar, vm::skipAvatarOnboarding, vm::cancelAvatar, Modifier.fillMaxSize().background(MiraPalette.Ink).safeDrawingPadding(), exit, if (BuildConfig.COMPETITION_ENGLISH) null else ({ vm.setLanguage(if(t.ko) Language.EN else Language.KO) }),
                photoPicker = { AvatarPhotoPicker(t.ko, !portrait.busy, vm::importAvatar) })
        } else {
        CompositionLocalProvider(LocalAvatarImage provides portrait.active, LocalAvatarExpressions provides portrait.expressions, LocalSpeechOpening provides if (reducedMotion || avatar.frozen) 0f else voice.mouthOpen) {
        val accent = MiraPalette.accent(state.data.stage)
        val menuState = remember { mutableStateOf(false) }
        val available = settingsPages.isEmpty() && !roomsOpen && !voiceSheetOpen && !reducedMotion &&
            !menuState.value && LocalWindowInfo.current.isWindowFocused
        val ambientGlitch = key(room.id) { rememberAmbientGlitch(state, available, horrorOptions) }
        val allowTypingScene = available && state.loaded && state.data.chatMode == ChatMode.GLITCH &&
            state.data.intensity == 2 && horrorOptions.unicode && !state.directorPreferences.enabled && !state.busy &&
            state.effect == null && !HorrorOptOut.requested(state.data.messages.lastOrNull { it.role == Role.USER }?.text.orEmpty())
        var typedScare by remember(room.id, allowTypingScene) { mutableStateOf(false) }
        var lastTypedScare by remember(room.id) { mutableLongStateOf(-1L) }
        LaunchedEffect(typedScare) { if (typedScare) { delay(900); typedScare = false } }
        val glitch = if (available) horrorFrame.intrusion ?: if (typedScare) SceneEffect.DRAFT_TAKEOVER else ambientGlitch else null
        val illusion = glitch?.takeIf { it.enabled && it.illusion != null }
        val duration = state.effect?.envelope?.proposal?.scene?.steps?.firstOrNull { it.effect == illusion }?.durationMs ?: 900L
        val fraction = if (directedScene) moment.progress else illusionProgress(illusion, state.effect?.envelope?.id, 900L)
        val lastReply = state.effect?.targetMessageId ?: state.data.messages.lastOrNull { it.role == Role.MIRA }?.id
        val mirror = remember(illusion, state.data.messages) {
            if (illusion == SceneEffect.STYLE_ECHO) punctuationEcho(state.data.messages.asReversed()
                .asSequence().filter { it.role == Role.USER }.take(6).map { it.text }.toList()) else null
        }
        val older = remember(illusion, state.data.messages, lastReply) {
            if (illusion == SceneEffect.HISTORY_REWRITE) state.data.messages.takeWhile { it.id != lastReply }.lastOrNull { it.role == Role.MIRA }?.id else null
        }
        val textGlitches = state.loaded && state.data.chatMode == ChatMode.GLITCH && state.data.intensity == 2 && !reducedMotion &&
            !HorrorOptOut.requested(state.data.messages.lastOrNull { it.role == Role.USER }?.text.orEmpty())
        val manualHistory = available && textGlitches && horrorOptions.unicode && state.data.consent.history &&
            !state.directorPreferences.enabled && !state.busy && state.effect == null && historyStart != null &&
            destination == null && jumpedMessageId == null
        var scrollEcho by remember(room.id, manualHistory, state.data.revision) { mutableStateOf<String?>(null) }
        var lastScrollEcho by remember(room.id) { mutableLongStateOf(-1L) }
        LaunchedEffect(room.id, manualHistory, state.data.revision) {
            if (manualHistory) {
                val now = SystemClock.elapsedRealtime()
                if (lastScrollEcho < 0 || now - lastScrollEcho >= 900_000) {
                    val visibleIds = listState.layoutInfo.visibleItemsInfo.map { it.key }.toSet()
                    val old = messages.firstOrNull { it.role == Role.MIRA && it.id != lastReply && it.id in visibleIds }
                    if (old != null) {
                        lastScrollEcho = now
                        scrollEcho = old.id
                        try { delay(850) } finally { scrollEcho = null }
                    }
                }
            }
        }
        val returning = rememberReturnPulse(room.id, textGlitches && horrorOptions.atmosphere && lastReply != null &&
            settingsPages.isEmpty() && !roomsOpen && !voiceSheetOpen && !state.busy && state.effect == null)
        if (available && horrorOptions.sound && voice.phase == VoicePhase.IDLE) IllusionSound(illusion)
        Box(Modifier.fillMaxSize().background(MiraPalette.Ink), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 720.dp).fillMaxSize().safeDrawingPadding().imePadding()) {
                ChatHeader(state, avatar, horrorFrame, availability, t, accent, vm::setDemo, title,
                    { keyboard?.hide(); focus.clearFocus(); roomsOpen = true },
                    {
                        keyboard?.hide(); focus.clearFocus(); settingsPages = listOf(SettingsPage.HOME)
                    }, exit, glitch, menuState, fraction)
                HorizontalDivider(color = MiraPalette.Line.copy(alpha = .5f))
                if(!portrait.loaded && portrait.notice==com.aislebyte.mira.avatar.AvatarNotice.STORAGE_FAILED) {
                    Row(Modifier.fillMaxWidth().background(MiraPalette.Panel).padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically) {
                        Text(t("외형을 불러오지 못했어요.","Could not load your appearance."),Modifier.weight(1f),style=MaterialTheme.typography.bodySmall)
                        TextButton(onClick=vm::retryAvatarLoad,modifier=Modifier.testTag("avatar_retry_load_inline")) { Text(t("다시 불러오기","Retry")) }
                    }
                }
                if (state.effect != null) {
                    Row(Modifier.fillMaxWidth().background(MiraPalette.Panel).padding(start = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(MiraIcons.Spark, null, Modifier.size(15.dp), tint = MiraPalette.Rose)
                        val origin = if (state.effect?.envelope?.trigger == EventTrigger.APP_USAGE) t("사용량 기반 · ", "Usage-based · ") else ""
                        Text(origin + if (state.effect?.envelope?.source == StorySource.SCRIPTED_DEMO) {
                            if (directedScene) t("모의 자동 연출 · 실제 AI 추론 아님", "Mock directed scene · no AI inference") else t("스크립트 데모 이야기 · 허구의 연출", "Scripted demo story · fictional effect")
                        } else if (state.effect?.envelope?.source == StorySource.LOCAL_RULES) {
                            t("기기 내 규칙으로 선택한 장면", "Scene chosen by on-device rules")
                        } else {
                            if (directedScene) t("클라우드 설계 · Nano 재생 · 허구의 연출", "Cloud design, Nano playback · fictional effect") else t("클라우드 제안 이야기 · 허구의 연출", "Cloud-proposed story · fictional effect")
                        }, Modifier.weight(1f).padding(start = 8.dp).testTag("story_source_${state.effect?.envelope?.source?.name}"), style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { vm.stopEffect() }, modifier = Modifier.testTag("stop_effect")) { Text(t("즉시 복구", "Recover now")) }
                    }
                }
                val unanswered = retryTarget?.takeIf { it.previousReplyId == null }
                if (state.notice != Notice.READY || !state.loaded || unanswered != null) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                        if (!state.loaded && state.notice == Notice.READY) {
                            Text(t("대화를 준비하고 있어요…", "Preparing your conversation…"),
                                style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
                        } else if (state.notice != Notice.READY) {
                            Text(noticeLabel(state.notice, t), style = MaterialTheme.typography.bodySmall,
                                color = if (state.notice == Notice.FAILED) MiraPalette.Rose else MiraPalette.Muted)
                        }
                        if (!state.loaded && state.notice != Notice.READY) {
                            TextButton(onClick = vm::retryOpen) { Text(t("저장소 다시 열기", "Retry storage")) }
                        }
                        if (unanswered != null) ReplyRetryButton(t) { vm.retryReply(unanswered) }
                    }
                }
                LaunchedEffect(listState) {
                    snapshotFlow {
                        jumpedMessageId == null && listState.layoutInfo.totalItemsCount > 0 && !listState.canScrollForward
                    }.collect { followLatest ->
                        if (followLatest) historyStartId = null
                    }
                }
                val showPreparing = state.busy && !(state.directorPreferences.enabled && state.interactionPhase == InteractionPhase.PLANNING)
                // Respond to reply replacement as well as appended turns. Scroll outside the measure pass.
                LaunchedEffect(messages.lastOrNull()?.id, keyboardVisible, showPreparing, reducedMotion, historyStart == null) {
                    if (messages.isNotEmpty() && historyStart == null && destination == null && jumpedMessageId != messages.last().id) {
                        // A new turn can arrive before the latest search hit's highlight expires.
                        jumpedMessageId = null
                        val last = messages.lastIndex + if (showPreparing) 1 else 0
                        if (reducedMotion) listState.scrollToItem(last) else listState.animateScrollToItem(last)
                    }
                }
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    val compact = keyboardVisible || maxHeight < 400.dp || LocalDensity.current.fontScale * appearance.fontSizePercent / 100f >= 1.3f
                    val roomy = maxHeight > 580.dp
                    Column(Modifier.fillMaxSize()) {
                        if (firstMessage > 0) {
                            TextButton(onClick = {
                                val start = (firstMessage - pageSize).coerceAtLeast(0)
                                visibleCount = chatMessages.size - start
                                historyStartId = chatMessages[start].id
                            }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                                Text(t("이전 대화 더 보기", "Load earlier messages"))
                            }
                        }
                        LazyColumn(Modifier.weight(1f).fillMaxWidth().nestedScroll(historyScroll).testTag("conversation_list"), state = listState,
                            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                            if (messages.isEmpty()) item("welcome") {
                                val welcomeSize = if (!compact && roomy && !state.busy) Modifier.fillParentMaxHeight(.85f) else Modifier
                                Box(welcomeSize.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                    ChatWelcome(t, compact, state.loaded && input.isBlank() && attachment == null,
                                        pickPhoto = { pickAttachment { redactPhoto.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) } },
                                        fillDraft = { input = it })
                                }
                            }
                            items(messages, key = { it.id }) { message ->
                                val retry = retryTarget?.takeIf { it.previousReplyId == message.id }?.let { target ->
                                    { vm.retryReply(target) }
                                }
                                val sources = if (message.memorySourceIds.isEmpty()) emptyList() else state.data.memorySourcesFor(message)
                                ChatMessage(message, state, horrorFrame, t,
                                    memoryEcho?.takeIf { message.id == state.effect?.targetMessageId },
                                    state.data.memories.any { it.sourceMessageId == message.id },
                                    voice.speakingMessageId == message.id, message.id == jumpedMessageId, retry, {
                                        if (voice.speakingMessageId == message.id) vm.stopVoice()
                                        else if (voice.enabled && voice.ttsReady) vm.readMessage(message.id)
                                        else voiceSheetOpen = true
                                    }, if (sources.isEmpty()) null else ({ sourceReplyId = message.id }), { vm.remember(message.id) },
                                    spatialCue = illusion.takeIf { message.id == lastReply }, sceneProgress = fraction,
                                    projected = when {
                                        (message.id == older || message.id == scrollEcho) -> t("여기에는 원래 아무 말도 없었어.", "There used to be nothing here.")
                                        message.id == lastReply && mirror != null -> message.text.trimEnd() + " " + mirror
                                        message.id == lastReply && (illusion == SceneEffect.RETRACTED_REPLY || illusion == SceneEffect.TEXT_DECAY || illusion == SceneEffect.ACROSTIC_REPLY) ->
                                            projectedReply(message.text, illusion, fraction, t.ko,
                                                state.data.messages.lastOrNull { it.role == Role.USER }?.text.orEmpty())
                                        else -> null
                                    })
                            }
                            if (showPreparing) item("preparing") { key(state.activeRequestId) { PreparingResponse(state.demo, state.interactionPhase, reducedMotion, t, accent,
                                available && textGlitches && horrorOptions.unicode) } }
                        }
                    }
                    HorrorAtmosphere(horrorFrame, Modifier.matchParentSize())
                    if (illusion != SceneEffect.FALSE_DISMISS) IllusionOverlay(illusion, fraction,
                        returning && available && state.effect == null, t, Modifier.matchParentSize(), duration)
                    AvatarCloseUp(closeUp && showCloseUp && (!composed || horrorFrame.face != null), t.ko, Modifier.matchParentSize(), horrorFrame.face)
                    if (historyStart != null && listState.canScrollForward) {
                        OutlinedButton(
                            onClick = {
                                jumpedMessageId = null
                                historyStartId = null
                                visibleCount = pageSize
                            },
                            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 20.dp, bottom = 8.dp)
                                .testTag("scroll_to_latest"),
                            colors = ButtonDefaults.outlinedButtonColors(containerColor = MiraPalette.Elevated,
                                contentColor = MiraPalette.Text),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Icon(MiraIcons.Chevron, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(t("최신 메시지", "Latest messages"))
                        }
                    }
                }
                if (illusion == SceneEffect.FALSE_DISMISS) PhantomDismiss(fraction, t)
                VoiceActivityBar(voice.phase, t.ko, vm::stopVoice, Modifier.padding(horizontal = 16.dp), "voice_chat_stop", "voice_chat_phase")
                if (state.loaded && !state.demo && !state.busy && state.effect == null) {
                    ChatAiReadiness(availability, checkingAi, t, vm::downloadModel, vm::refreshAvailability) {
                        keyboard?.hide()
                        focus.clearFocus()
                        settingsPages = listOf(SettingsPage.DIAGNOSTICS)
                    }
                }
                if (state.loaded && state.effect == null && vm.breakupPhotoOffer.value) {
                    Surface(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("breakup_photo_offer"),
                        shape = MaterialTheme.shapes.medium,
                        color = MiraPalette.Panel,
                        contentColor = MiraPalette.Text,
                    ) {
                        Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(t("원하면 함께 찍은 사진을 정리할 수 있어요.", "You can sort through photos together, if you want."),
                                Modifier.weight(1f).padding(vertical = 8.dp), style = MaterialTheme.typography.bodySmall)
                            TextButton(
                                onClick = {
                                    hideComposerKeyboard()
                                    vm.stopVoice()
                                    vm.breakupPhotoOffer.value = false
                                    personPhotos = PersonPhotoCleanupState()
                                },
                                modifier = Modifier.testTag("breakup_photo_open"),
                            ) { Text(t("사진 정리", "Review photos")) }
                            IconButton(onClick = { vm.breakupPhotoOffer.value = false },
                                modifier = Modifier.size(48.dp).testTag("breakup_photo_dismiss")) {
                                Icon(MiraIcons.Close, t("사진 정리 안내 닫기", "Dismiss photo suggestion"), Modifier.size(18.dp))
                            }
                        }
                    }
                }
                ChatComposer(
                    input = input,
                    onChange = {
                        if (it.length <= 1000) {
                            val now = SystemClock.elapsedRealtime()
                            if (allowTypingScene && input.length < 6 && it.length >= 6 && (lastTypedScare < 0 || now - lastTypedScare >= 900_000) &&
                                state.data.messages.any { message -> message.role == Role.MIRA } && !HorrorOptOut.requested(it)) {
                                lastTypedScare = now
                                typedScare = true
                            }
                            if (it.isEmpty() || HorrorOptOut.requested(it)) typedScare = false
                            input = it
                            attachmentFeedback = null
                        }
                    },
                    state = state, t = t, send = ::send, cancel = vm::cancel, echo = glitch == SceneEffect.COMPOSER_ECHO,
                    draftProjection = if (illusion == SceneEffect.DRAFT_TAKEOVER) ghostDraft(input, t("나가지 마", "Stay here"), fraction) else null,
                    voice = { voiceSheetOpen = true },
                    attachment = attachment,
                    attachmentFeedback = attachmentFeedback,
                    onAttachImage = {
                        pickAttachment { attachImage.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
                    },
                    onAttachDocument = { pickAttachment { attachDocument.launch(Unit) } },
                    onReviewDocument = { openSecureDocument() },
                    onPhotoQuiz = { openPhotoQuiz() },
                    onRelay = { hideComposerKeyboard(); vm.stopVoice(); relayEditor = com.aislebyte.mira.sharing.RelayEditor() },
                    onPocketGame = { hideComposerKeyboard(); vm.stopVoice(); gameTheme = "" },
                    onCaptureLibrary = { openCaptures("") },
                    onDuplicatePhotos = { hideComposerKeyboard(); vm.stopVoice(); duplicatePhotos = DuplicatePhotoState() },
                    onRemoveImage = {
                        attachment = null
                        attachmentFeedback = null
                    },
                )
            }
            SignalLossShade(horrorFrame, signalLossOpacity, Modifier.matchParentSize())
            CompositionLocalProvider(LocalOverscrollFactory provides null) {
            settingsPages.lastOrNull()?.let { page ->
                SettingsPanel(
                    state = state,
                    vm = vm,
                    page = page,
                    navigate = { if (it != settingsPages.lastOrNull()) settingsPages = settingsPages + it },
                    back = { focusedMemoryId = null; settingsPages = settingsPages.dropLast(1) },
                    close = { focusedMemoryId = null; settingsPages = emptyList() },
                    deleteAll = { confirmDelete = true },
                    draft = input,
                    useVoiceDraft = { input = it; settingsPages = emptyList() },
                    focusedMemoryId = focusedMemoryId,
                )
            }
            if (roomsOpen) {
                RoomPickerDialog(t, navigation, state.data.consent.takeIf { state.loaded },
                    { rooms.select(it, vm) }, { rooms.create(vm) },
                    rooms::rename, rooms::delete, onSearch = {
                        roomsOpen = false
                        searchOpen = true
                    }) { roomsOpen = false }
            }
            if (searchOpen) {
                ConversationSearchDialog(t, rooms, roomIndex, state.data.revision.consent, onSelect = { hit ->
                    searchOpen = false
                    hideComposerKeyboard()
                    rooms.openSavedMessage(hit, vm)
                }) { searchOpen = false }
            }
            if (selectedSources.isNotEmpty()) {
                AlertDialog(onDismissRequest = { sourceReplyId = null },
                    properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
                    title = { Text(t("답변에 제공된 기억", "Memories supplied for this reply")) },
                    text = {
                        LazyColumn(Modifier.heightIn(max = 300.dp).testTag("memory_sources_list"),
                            verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(selectedSources, key = { it.id }) { memory ->
                                Column {
                                    Text(memory.text)
                                    TextButton(
                                        onClick = {
                                            sourceReplyId = null
                                            focusedMemoryId = memory.id
                                            settingsPages = listOf(SettingsPage.MEMORIES)
                                        },
                                        contentPadding = PaddingValues(horizontal = 0.dp),
                                        modifier = Modifier.testTag("manage_source_memory"),
                                    ) { Text(t("이 기억 관리", "Manage this memory")) }
                                }
                            }
                        }
                    },
                    confirmButton = { TextButton(onClick = { sourceReplyId = null }) { Text(t("닫기", "Close")) } })
            }
            if (voiceSheetOpen) {
                VoicePanel(vm, voice, t.ko, state.busy || state.effect != null || !state.loaded, input,
                    { input = it; voiceSheetOpen = false }) { voiceSheetOpen = false }
            }
            expressionOffer?.takeIf { it === portrait.active }?.let { face ->
                val targets = portrait.expressionTargets
                AvatarExpressionDialog(face, targets, t.ko, { vm.generateAvatarExpressions(face, targets) }, vm::dismissExpressionOffer)
            }
            settingSuggestions?.let { suggestions ->
                DeviceSettingsGuide(suggestions, t.ko) { settingSuggestions = null }
            }
            personPhotos?.let { editor ->
                PersonPhotoCleanupPanel(t.ko, editor, vm.viewModelScope) { personPhotos = null }
            }
            if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false }, icon = { Icon(MiraIcons.Trash, null, tint = MiraPalette.Rose) },
                title = { Text(t("이 방의 대화를 지울까요?", "Clear this conversation?")) },
                text = { Text(t("이 방의 대화와 연결된 기억을 삭제해요. 진행 중인 답변은 취소돼요. 이 작업은 되돌릴 수 없어요.", "Delete this room's chat and linked memories and cancel active replies. This cannot be undone.")) },
                confirmButton = { TextButton(onClick = { input = ""; attachment = null; attachmentFeedback = null; vm.clear(); confirmDelete = false }, colors = ButtonDefaults.textButtonColors(contentColor = MiraPalette.Rose)) { Text(t("모두 삭제", "Delete everything")) } },
                dismissButton = { TextButton(onClick = { confirmDelete = false }, modifier = Modifier.testTag("delete_all_cancel")) { Text(t("돌아가기", "Go back")) } })
            }
        }
        }
        }
        TerminalLanguageSweep(vm.languageSweep.intValue, reducedMotion, Modifier.matchParentSize())
        }
        gameTheme?.let { theme ->
            key(vm, theme) { PocketGamePanel(theme, t, vm::gameText) { gameTheme = null } }
        }
        if (photoQuizOpen) PhotoQuizPanel(t, vm.photoQuizProgress, vm.viewModelScope, vm::closePhotoQuiz)
        captureQuestion?.let { query ->
            CaptureLibraryPanel(vm.captureLibrary, query.takeIf { it.isNotEmpty() }, t, vm::suggestCaptureTerms, suggestRedactions = vm::suggestScreenshotRedactions) { captureQuestion = null }
        }
        duplicatePhotos?.let { editor ->
            DuplicatePhotoPanel(t, editor, vm.viewModelScope) {
                editor.commit?.cancel()
                duplicatePhotos = null
            }
        }
        if (secureDocumentOpen) key(documentSession) {
            SecureDocumentPanel(t.ko, initialReviewDocument, { initialReviewDocument = null }) {
                initialReviewDocument = null
                secureDocumentOpen = false
            }
        }
        redaction?.let { editor ->
            ScreenshotRedactionPanel(t.ko, vm::suggestScreenshotRedactions, editor) { redaction = null }
        }
        relayEditor?.takeIf { sharedMedia.offer == null }?.let { editor ->
            key(editor) { com.aislebyte.mira.sharing.RelayDialog(t, editor) { relayEditor = null } }
        }
        sharedMedia.offer?.let { offer ->
            if (offer.text != null) key(offer) {
                com.aislebyte.mira.sharing.PrivateRewriteDialog(t, offer.text, vm::suggestPrivateTerms, onStart = {
                    hideComposerKeyboard()
                    vm.stopVoice()
                }, onRelay = {
                    hideComposerKeyboard()
                    vm.stopVoice()
                    relayEditor = com.aislebyte.mira.sharing.RelayEditor(offer.text)
                    sharedMedia.dismiss(offer)
                }) { sharedMedia.dismiss(offer) }
            } else SharedMediaOfferDialog(t, offer, onOpen = { file ->
                if (sharedMedia.offer === offer) {
                    sharedMedia.dismiss(offer)
                    hideComposerKeyboard()
                    vm.stopVoice()
                    when (file.kind) {
                        SharedKind.PHOTO -> {
                            secureDocumentOpen = false
                            initialReviewDocument = null
                            redaction = ScreenshotRedactionState(file.uri)
                        }
                        SharedKind.DOCUMENT -> {
                            redaction = null
                            openSecureDocument(file.uri)
                        }
                    }
                }
            }) { sharedMedia.dismiss(offer) }
        }
    }
}

internal sealed interface ChatAttachment {
    data class Photo(val uri: Uri) : ChatAttachment
    data class Document(val uri: Uri) : ChatAttachment
}

private val ambientEffects = listOf(SceneEffect.HEADER_SHIFT, SceneEffect.TITLE_ROLL,
    SceneEffect.DIVIDER_SLIP, SceneEffect.COMPOSER_ECHO)

@Composable
internal fun rememberAmbientGlitch(state: ChatState, available: Boolean, options: com.aislebyte.mira.horror.HorrorOptions = com.aislebyte.mira.horror.HorrorOptions(),
    random: kotlin.random.Random = kotlin.random.Random.Default): SceneEffect? {
    val glitch = state.loaded && state.data.chatMode == ChatMode.GLITCH
    val turn = state.data.nextTurn
    var due by rememberSaveable(glitch) { mutableLongStateOf(turn) }
    var previous by rememberSaveable(glitch) { mutableStateOf<SceneEffect?>(null) }
    val lastUser = remember(state.data.messages) { state.data.messages.lastOrNull { it.role == Role.USER } }
    val ready = glitch && available && !state.busy && state.effect == null &&
        !HorrorOptOut.requested(lastUser?.text.orEmpty())
    val palette = remember(state.data.intensity, state.directorPreferences.enabled, options) {
        if (state.data.intensity < 2 || state.directorPreferences.enabled) ambientEffects
        else ambientEffects + SceneEffect.enabledEffects.filter { cue ->
            when (cue.illusion) {
                IllusionChannel.TEXT -> options.unicode
                IllusionChannel.SCREEN -> options.atmosphere
                IllusionChannel.SOUND -> options.sound
                null -> false
            }
        }
    }
    var active by remember(glitch, ready, turn, palette) { mutableStateOf<SceneEffect?>(null) }
    LaunchedEffect(glitch, ready, turn, palette) {
        if (!ready || turn < due) return@LaunchedEffect
        delay(400)
        val choices = if (previous == null) ambientEffects else palette
        val selected = choices.filterNot { it == previous }.random(random)
        due = turn + random.nextInt(3, 8)
        previous = selected
        active = selected
        delay(900)
        active = null
    }
    return active
}

@Composable
internal fun ChatHeader(state: ChatState, avatar: AvatarPresentation, frame: HorrorVisualFrame, availability: Availability, t: MiraCopy, accent: Color, setDemo: (Boolean) -> Unit, title: String, rooms: () -> Unit, settings: () -> Unit, exit: () -> Unit, glitch: SceneEffect? = frame.intrusion, menuState: MutableState<Boolean> = remember { mutableStateOf(false) }, sceneProgress: Float = 0f) {
    var modeMenu by menuState
    val headerShift = if (glitch != SceneEffect.HEADER_SHIFT) Modifier else Modifier.testTag("glitch_header_shift").drawWithContent {
        drawContent()
        clipRect(top = size.height * .38f, bottom = size.height * .58f) {
            drawRect(accent.copy(alpha = .25f))
            translate(left = 4.dp.toPx()) { this@drawWithContent.drawContent() }
        }
    }
    val seam = if (glitch != SceneEffect.DIVIDER_SLIP) Modifier else Modifier.testTag("glitch_divider_slip").drawBehind {
        val base = size.height - 1.dp.toPx()
        val raised = base - 4.dp.toPx()
        val ink = accent.copy(alpha = .65f)
        val start = size.width * .28f
        val end = size.width * .67f
        drawLine(ink, Offset(0f, base), Offset(start, base), 1.dp.toPx())
        drawLine(ink, Offset(start, raised), Offset(end, raised), 1.dp.toPx())
        drawLine(ink, Offset(end, base), Offset(size.width, base), 1.dp.toPx())
    }
    val density = LocalDensity.current
    val windowHeight = with(density) { LocalWindowInfo.current.containerSize.height.toDp() }
    val compactPortrait = WindowInsets.ime.getBottom(density) > 0 || windowHeight < 540.dp || density.fontScale >= 1.3f
    val portraitSize = if (compactPortrait) 48.dp else 96.dp
    Row(Modifier.fillMaxWidth().then(seam).padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = rooms, modifier = Modifier.size(48.dp).testTag("conversation_rooms_button")) {
            Icon(MiraIcons.Rooms, t("대화방", "Conversations"), Modifier.size(19.dp), tint = MiraPalette.Muted)
        }
        Column(Modifier.weight(1f).then(headerShift), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(if (glitch == SceneEffect.PORTRAIT_CREEP) Modifier.testTag("portrait_creep") else Modifier) {
                MiraAvatar(state.data.stage, avatar.emotion, avatar.frozen, "MIRA", Modifier.size(portraitSize).then(
                    if (glitch == SceneEffect.PORTRAIT_CREEP) Modifier.clip(CircleShape).drawWithContent {
                        val zoom = 1f + sceneProgress * (.10f + .017f * state.data.nextTurn.coerceIn(1L, 12L))
                        scale(zoom) { this@drawWithContent.drawContent() }
                        drawCircle(Color.Black.copy(alpha = .17f * sceneProgress))
                    } else Modifier).testTag("mira_avatar"),
                    reducedMotion = !avatar.animate, stateLabel = avatar.state.label(t.ko), terminal = true,
                    revealEyes = state.data.consent.horror && glitch == SceneEffect.PORTRAIT_CREEP && sceneProgress >= .68f,
                    horrorActive = state.data.consent.horror && (avatar.horrorActive ||
                        glitch == SceneEffect.PORTRAIT_CREEP && sceneProgress >= .68f))
                if (frame.intrusion == SceneEffect.PORTRAIT_ABSENCE) {
                    Box(Modifier.align(Alignment.CenterEnd).offset(x = 10.dp).size(18.dp)
                        .border(1.dp, MiraPalette.Muted, CircleShape).testTag("director_empty_portrait"))
                }
                if (frame.avatarMark != null) Text(frame.avatarMark, style = MaterialTheme.typography.labelMedium,
                    color = MiraPalette.Text, modifier = Modifier.align(Alignment.BottomEnd)
                        .background(MiraPalette.Panel, CircleShape).testTag("director_mark_avatar").clearAndSetSemantics {})
            }
            Box(contentAlignment = Alignment.Center) {
                TextButton(onClick = { modeMenu = true }, enabled = state.loaded, modifier = Modifier.fillMaxWidth().testTag("mode_button"), contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val roll = if (glitch != SceneEffect.TITLE_ROLL) Modifier else Modifier.testTag("glitch_title_roll").drawWithContent {
                                val split = size.height * .42f
                                clipRect(bottom = size.height - split) {
                                    translate(top = -split) { this@drawWithContent.drawContent() }
                                }
                                clipRect(top = size.height - split) {
                                    translate(top = size.height - split) { this@drawWithContent.drawContent() }
                                }
                            }
                            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).then(roll),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace), color = MiraPalette.Text)
                            Icon(MiraIcons.Chevron, null, Modifier.padding(start = 5.dp).size(13.dp), tint = MiraPalette.Muted)
                        }
                        val subtitle = if (state.demo) {
                            t("스크립트 데모 · 실제 AI 추론 아님", "Scripted demo · no AI inference")
                        } else {
                            val status = when (availability) {
                                Availability.AVAILABLE -> t("기기 AI", "On-device AI")
                                Availability.DOWNLOADING -> t("기기 AI 준비 중", "Preparing on-device AI")
                                else -> t("기기 AI 준비 필요", "On-device AI not ready")
                            }
                            t.modeTitle(state.data.chatMode) + " · " + status
                        }
                        Text(subtitle, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelSmall, color = if (state.demo) accent else MiraPalette.Muted)
                    }
                }
                DropdownMenu(expanded = modeMenu, onDismissRequest = { modeMenu = false }, containerColor = MiraPalette.Panel) {
                    DropdownMenuItem(text = { Column { Text(t("기기 AI", "On-device AI")); Text(availabilityLabel(availability, t), style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted) } },
                        leadingIcon = { Icon(MiraIcons.Shield, null, Modifier.size(18.dp)) },
                        trailingIcon = { if (!state.demo) Icon(MiraIcons.Check, t("선택됨", "Selected"), Modifier.size(18.dp)) },
                        onClick = { setDemo(false); modeMenu = false })
                    DropdownMenuItem(text = { Column { Text(t("스크립트 데모", "Scripted demo")); Text(t("고정 대사 · 실제 AI 추론 아님", "Preset dialogue · no AI inference"), style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted) } },
                        leadingIcon = { Icon(MiraIcons.Spark, null, Modifier.size(18.dp)) },
                        trailingIcon = { if (state.demo) Icon(MiraIcons.Check, t("선택됨", "Selected"), Modifier.size(18.dp)) },
                        onClick = { setDemo(true); modeMenu = false }, modifier = Modifier.testTag("demo_switch"))
                    HorizontalDivider(color = MiraPalette.Line)
                    Text(if (state.data.consent.history) t("이 기기에만 대화 저장", "Chat saved on this device") else
                        t("대화 저장 꺼짐", "Chat saving off"),
                        style = MaterialTheme.typography.labelMedium, color = MiraPalette.Muted,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
                    DropdownMenuItem(text = { Text(t("앱 나가기", "Exit app")) },
                        leadingIcon = { Icon(MiraIcons.Exit, null, Modifier.size(18.dp)) },
                        onClick = { modeMenu = false; exit() }, modifier = Modifier.testTag("menu_exit"))
                }
            }
        }
        IconButton(onClick = settings, modifier = Modifier.size(48.dp).testTag("settings_button")) { Icon(MiraIcons.Settings, t("설정", "Settings"), Modifier.size(19.dp), tint = MiraPalette.Muted) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChatWelcome(t: MiraCopy, compact: Boolean,
    showStarters: Boolean, pickPhoto: () -> Unit, fillDraft: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = if (compact) 12.dp else 22.dp, bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(t("무슨 이야기를 나눌까요?", "What's on your mind?"), textAlign = TextAlign.Center,
            style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge, maxLines = 2)
        if (showStarters) {
            FlowRow(Modifier.padding(top = 18.dp).fillMaxWidth(), maxItemsInEachRow = 2,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Starter(t("오늘 있었던 일 이야기하기", "Talk about my day"), Modifier.testTag("starter_check_in")) {
                    fillDraft(t("오늘 하루를 정리하고 싶어", "I'd like to talk about my day"))
                }
                Starter(t("사진에서 글자 가리기", "Hide text in a photo"), Modifier.testTag("starter_redact_photo"), pickPhoto)
            }
        }
    }
}

@Composable
private fun Starter(label: String, modifier: Modifier = Modifier, action: () -> Unit) {
    OutlinedButton(onClick = action, modifier = modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(6.dp), border = BorderStroke(.5.dp, MiraPalette.Line),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MiraPalette.Text),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun ChatMessage(
    message: Message, state: ChatState, frame: HorrorVisualFrame, t: MiraCopy,
    memoryEcho: String?, saved: Boolean, speaking: Boolean, highlighted: Boolean, retry: (() -> Unit)?,
    read: () -> Unit, showSources: (() -> Unit)?, remember: () -> Unit, projected: String? = null,
    spatialCue: SceneEffect? = null, sceneProgress: Float = 0f,
) {
    val typography = MaterialTheme.typography.bodyLarge
    val chatBody = typography.copy(lineHeight = typography.fontSize * 1.75f)
    val user = message.role == Role.USER
    val affected = state.effect?.targetMessageId == message.id
    val context = LocalContext.current
    var copied by remember(message.id) { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { delay(1800); copied = false } }
    val display = projected ?: if (affected) HorrorVisualPolicy.render(message.text, frame) else message.text
    Column(
        Modifier.fillMaxWidth().then(if (highlighted) {
            Modifier.background(MiraPalette.Sage.copy(alpha = .12f), RoundedCornerShape(12.dp))
                .testTag("conversation_search_target")
        } else Modifier),
        horizontalAlignment = Alignment.Start,
    ) {
        Text(if (user) t("나 ›", "You ›") else "MIRA ›",
            color = if (user) MiraPalette.Muted else MiraPalette.Sage,
            style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
            modifier = Modifier.padding(bottom = 3.dp))
        if (user) {
            SelectionContainer {
                Text(display, style = chatBody, modifier = Modifier.testTag("message_USER"))
            }
            if (state.data.consent.memory) TextButton(onClick = remember, enabled = !saved, contentPadding = PaddingValues(horizontal = 5.dp, vertical = 0.dp), modifier = Modifier.heightIn(min = 40.dp)) {
                Icon(MiraIcons.Bookmark, null, Modifier.size(13.dp)); Spacer(Modifier.width(5.dp)); Text(if (saved) t("기억했어요", "Remembered") else t("기억하기", "Remember"), style = MaterialTheme.typography.labelSmall)
            }
        } else {
            if (message.provider == Provider.SCRIPTED_DEMO) {
                Text(t("스크립트 데모", "Scripted demo"), style = MaterialTheme.typography.labelSmall,
                    color = MiraPalette.Muted, modifier = Modifier.padding(bottom = 6.dp).testTag("provider_SCRIPTED_DEMO"))
            } else if (message.provider == Provider.ON_DEVICE && state.demo) {
                Text(t("기기 AI", "On-device AI"), style = MaterialTheme.typography.labelSmall,
                    color = MiraPalette.Muted, modifier = Modifier.padding(bottom = 6.dp))
            }
            Surface(color = if (affected) MiraPalette.Panel else Color.Transparent, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()
                .then(when (spatialCue) {
                    SceneEffect.TYPE_LURCH -> Modifier.testTag("type_lurch")
                    SceneEffect.STYLE_ECHO -> if (projected != null) Modifier.testTag("style_echo") else Modifier
                    SceneEffect.ACROSTIC_REPLY -> Modifier.testTag("acrostic_reply")
                    SceneEffect.BUBBLE_DRIFT -> Modifier.testTag("bubble_drift").padding(start = (80f * sceneProgress).dp)
                    else -> Modifier
                })) {
                Row(verticalAlignment = Alignment.Bottom) {
                    SelectionContainer(Modifier.weight(1f, fill = false)) {
                        val label: @Composable () -> Unit = {
                            val lurch = spatialCue == SceneEffect.TYPE_LURCH
                            val scale = if (!lurch) 1f else if (sceneProgress < .70f) 1f - sceneProgress * .45f else 1.55f
                            Text(display, color = when {
                                affected && frame.intrusion == SceneEffect.REPLY_VOID -> Color.Transparent
                                lurch && sceneProgress < .70f -> MiraPalette.Muted
                                else -> Color.Unspecified
                            }, style = chatBody.copy(fontSize = chatBody.fontSize * scale, lineHeight = chatBody.lineHeight * scale),
                                modifier = Modifier.testTag("message_MIRA").clearAndSetSemantics { text = AnnotatedString(message.text) })
                        }
                        if (projected != null || (affected && frame.intrusion == SceneEffect.IME_UNSETTLED)) DisableSelection { label() } else label()
                    }
                    if (affected && frame.replyMark != null) Text(frame.replyMark, style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.testTag("director_mark_reply").clearAndSetSemantics {})
                }
            }
            if (affected && (frame.intrusion == SceneEffect.STRAY_TYPING || frame.intrusion == SceneEffect.DOT_ARRIVAL)) {
                Surface(Modifier.align(Alignment.End).padding(top = 5.dp).testTag("director_stray_typing").clearAndSetSemantics {},
                    color = MiraPalette.UserBubble, shape = RoundedCornerShape(14.dp)) {
                    Text(if (frame.intrusion == SceneEffect.DOT_ARRIVAL) "··" else "···", Modifier.padding(horizontal = 14.dp, vertical = 4.dp), color = MiraPalette.Text)
                }
            }
            if (affected && frame.secondBubble != null) {
                Surface(
                    modifier = Modifier.padding(top = 5.dp, start = 12.dp)
                        .testTag(when {
                            state.effect?.envelope?.proposal?.scene?.glyphPath != null -> "director_mark_bubble"
                            frame.secondBubble.isEmpty() -> "horror_empty_bubble"
                            frame.secondBubble == "···" -> "horror_second_typing"
                            else -> "horror_second_greeting"
                        }).clearAndSetSemantics {},
                    color = MiraPalette.Panel, shape = RoundedCornerShape(12.dp),
                ) {
                    if (frame.secondBubble.isEmpty()) Spacer(Modifier.size(width = 44.dp, height = 26.dp))
                    else Text(frame.secondBubble, modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        style = MaterialTheme.typography.bodyMedium, color = MiraPalette.Muted)
                }
            }
            if (memoryEcho != null) {
                Text(t("기억의 메아리", "Memory echo"),
                    modifier = Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.labelSmall, color = MiraPalette.Rose)
                Text(HorrorVisualPolicy.render(memoryEcho, frame),
                    modifier = Modifier.testTag("local_memory_echo").clearAndSetSemantics {
                        text = AnnotatedString(memoryEcho)
                    },
                    style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
            }
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = {
                    val clip = ClipData.newPlainText("MIRA", message.text)
                    if (Build.VERSION.SDK_INT >= 33) clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
                    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
                    copied = true
                }, modifier = Modifier.size(48.dp).testTag("copy_response").semantics { if (copied) liveRegion = LiveRegionMode.Polite }) { Icon(if (copied) MiraIcons.Check else MiraIcons.Copy,
                    if (copied) t("답변 복사 완료", "Response copied") else t("답변 복사", "Copy response"), Modifier.size(18.dp), tint = if (copied) MiraPalette.Sage else MiraPalette.Muted) }
                IconButton(onClick = read, enabled = !state.busy && state.effect == null, modifier = Modifier.size(48.dp).testTag("read_response")) {
                    Icon(if (speaking) MiraIcons.Stop else MiraIcons.Speaker, if (speaking) t("읽기 중단", "Stop reading") else t("답변 읽어주기", "Read response aloud"), Modifier.size(18.dp), tint = if (speaking) MiraPalette.Sage else MiraPalette.Muted)
                }
                if (retry != null) ReplyRetryButton(t, retry)
            }
            if (showSources != null) TextButton(onClick = showSources, modifier = Modifier.testTag("memory_sources")) {
                Icon(MiraIcons.Bookmark, null, Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(t("기억 출처", "Memory sources"))
            }
        }
    }
}

@Composable
private fun ReplyRetryButton(t: MiraCopy, retry: () -> Unit) {
    TextButton(onClick = retry, modifier = Modifier.testTag("retry_reply")) { Text(t("다시 답변", "Try again")) }
}

@Composable
private fun PreparingResponse(demo: Boolean, interaction: InteractionPhase, reducedMotion: Boolean, t: MiraCopy, accent: Color, strange: Boolean) {
    var delayed by remember(strange) { mutableStateOf(false) }
    LaunchedEffect(strange) { if (strange) { delay(10_000); delayed = true } }
    val progress = if (reducedMotion) 0f else {
        val transition = rememberInfiniteTransition(label = "response preparation")
        val value by transition.animateFloat(0f, 6.283f, infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "preparation dots")
        value
    }
    Row(Modifier.testTag("response_preparing").semantics { contentDescription = t("응답 준비 중", "Preparing a response") }, verticalAlignment = Alignment.CenterVertically) {
        Icon(MiraIcons.Spark, null, Modifier.size(17.dp), tint = accent); Spacer(Modifier.width(10.dp))
        Text(if (delayed) t("누군가 아직 입력 중…", "Someone is still typing…") else when (interaction) {
            InteractionPhase.PLANNING -> if (demo) t("스크립트 데모 이야기 준비 중", "Preparing scripted demo story") else t("이야기 흐름을 준비 중", "Preparing a story beat")
            InteractionPhase.REACTING -> t("MIRA의 반응을 준비 중", "Preparing MIRA's reaction")
            else -> if (demo) t("데모 응답 준비 중", "Preparing demo response") else t("답변을 준비하고 있어요", "Preparing a response")
        }, style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
        Spacer(Modifier.width(8.dp))
        repeat(3) { index -> Box(Modifier.padding(horizontal = 2.dp).size(4.dp).background(accent.copy(alpha = (.35f + .65f * ((sin(progress - index * 1.1f) + 1f) / 2f))), CircleShape)) }
    }
}

@Composable
internal fun ChatComposer(
    input: String,
    onChange: (String) -> Unit,
    state: ChatState,
    t: MiraCopy,
    send: () -> Unit,
    cancel: () -> Unit,
    voice: () -> Unit,
    attachment: ChatAttachment? = null,
    attachmentFeedback: String? = null,
    onAttachImage: (() -> Unit)? = null,
    onRemoveImage: () -> Unit = {},
    onReviewDocument: (() -> Unit)? = null,
    onDuplicatePhotos: (() -> Unit)? = null,
    onAttachDocument: (() -> Unit)? = null,
    onCaptureLibrary: (() -> Unit)? = null,
    onPhotoQuiz: (() -> Unit)? = null,
    onPocketGame: (() -> Unit)? = null,
    onRelay: (() -> Unit)? = null,
    echo: Boolean = false,
    draftProjection: String? = null,
) {
    val largeText = LocalDensity.current.fontScale * LocalAppearanceSettings.current.fontSizePercent / 100f >= 1.3f
    val redactingPhoto = input.isBlank() && attachment is ChatAttachment.Photo
    val documentAttached = attachment is ChatAttachment.Document
    val editor: @Composable (Modifier) -> Unit = { modifier ->
        BasicTextField(
            value = input, onValueChange = onChange, enabled = state.loaded,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MiraPalette.Text),
            cursorBrush = SolidColor(MiraPalette.Sage), maxLines = if (largeText) 2 else 5,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { send() }),
            modifier = modifier.heightIn(min = 48.dp).testTag("chat_input")
                .semantics { contentDescription = t("미라에게 메시지 보내기", "Message MIRA") },
            decorationBox = { field ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("›", color = MiraPalette.Sage,
                        style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier.padding(end = 8.dp).clearAndSetSemantics {})
                    Box(Modifier.weight(1f).padding(vertical = 9.dp), contentAlignment = Alignment.CenterStart) {
                        if (input.isEmpty()) Text(t("미라에게 메시지 보내기", "Message MIRA"),
                            style = MaterialTheme.typography.bodyLarge, color = MiraPalette.Muted)
                        field()
                        if (draftProjection != null) Box(Modifier.matchParentSize().background(MiraPalette.Panel)
                            .testTag("phantom_draft").clearAndSetSemantics {}, contentAlignment = Alignment.CenterStart) {
                            Text(draftProjection, color = MiraPalette.Text, maxLines = 2)
                        }
                    }
                }
            },
        )
    }
    val tools: @Composable () -> Unit = {
        if (onAttachImage != null || onAttachDocument != null || onReviewDocument != null || onDuplicatePhotos != null || onCaptureLibrary != null || onPhotoQuiz != null || onPocketGame != null || onRelay != null) {
            var expanded by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { expanded = true }, enabled = state.loaded,
                    modifier = Modifier.size(48.dp).testTag("chat_tools")) {
                    Icon(MiraIcons.Plus, t("첨부 및 도구", "Attachments and tools"),
                        Modifier.size(21.dp), tint = MiraPalette.Muted)
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false },
                    containerColor = MiraPalette.Panel) {
                    if (onAttachImage != null) DropdownMenuItem(
                        text = { Text(t("가리기용 이미지 첨부", "Attach image for redaction")) },
                        leadingIcon = { Icon(MiraIcons.Image, null, Modifier.size(18.dp)) },
                        onClick = { expanded = false; onAttachImage() },
                        modifier = Modifier.testTag("chat_attach_image"),
                    )
                    if (onAttachDocument != null) DropdownMenuItem(
                        text = { Text(t("문서 첨부 (PDF·TXT)", "Attach a document (PDF or TXT)")) },
                        leadingIcon = { Icon(MiraIcons.File, null, Modifier.size(18.dp)) },
                        onClick = { expanded = false; onAttachDocument() },
                        modifier = Modifier.testTag("chat_attach_document"),
                    )
                    if (onRelay != null) DropdownMenuItem(
                        text = { Text(t("AI 답변 교차 검토", "Cross-check AI answers")) },
                        leadingIcon = { Icon(MiraIcons.Rooms, null, Modifier.size(18.dp)) },
                        onClick = { expanded = false; onRelay() }, modifier = Modifier.testTag("chat_open_relay"),
                    )
                    if (onPhotoQuiz != null) DropdownMenuItem(
                        text = { Text(t("사진 추억 퀴즈", "Photo memory quiz")) },
                        leadingIcon = { Icon(MiraIcons.Quiz, null, Modifier.size(18.dp)) },
                        onClick = { expanded = false; onPhotoQuiz() },
                        modifier = Modifier.testTag("chat_open_photo_quiz"),
                    )
                    if (onPocketGame != null) DropdownMenuItem(
                        text = { Text(t("미니게임 만들기", "Create a mini game")) },
                        leadingIcon = { Icon(MiraIcons.Game, null, Modifier.size(18.dp)) },
                        onClick = { expanded = false; onPocketGame() },
                        modifier = Modifier.testTag("chat_open_game"),
                    )
                    if (onCaptureLibrary != null) DropdownMenuItem(
                        text = { Text(t("사진·캡처 보관함", "Saved photos & screenshots")) },
                        leadingIcon = { Icon(MiraIcons.Folder, null, Modifier.size(18.dp)) },
                        onClick = { expanded = false; onCaptureLibrary() },
                        modifier = Modifier.testTag("chat_open_captures"),
                    )
                    if (onDuplicatePhotos != null) DropdownMenuItem(
                        text = { Text(t("중복 사진 정리", "Duplicate photos")) },
                        leadingIcon = { Icon(MiraIcons.Copy, null, Modifier.size(18.dp)) },
                        onClick = { expanded = false; onDuplicatePhotos() },
                        modifier = Modifier.testTag("chat_open_duplicate_photos"),
                    )
                    if (onReviewDocument != null) DropdownMenuItem(
                        text = { Text(t("보안 문서 검토", "Review a secure document")) },
                        leadingIcon = { Icon(MiraIcons.Shield, null, Modifier.size(18.dp)) },
                        onClick = { expanded = false; onReviewDocument() },
                        modifier = Modifier.testTag("chat_open_secure_document"),
                    )
                }
            }
        }
    }
    val actions: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (state.busy) {
                IconButton(onClick = cancel, modifier = Modifier.size(48.dp).testTag("cancel_button")) {
                    Icon(MiraIcons.Stop, t("응답 취소", "Cancel response"), Modifier.size(20.dp), tint = MiraPalette.Rose)
                }
            } else {
                IconButton(onClick = voice, enabled = state.loaded, modifier = Modifier.size(48.dp).testTag("open_voice")) {
                    Icon(MiraIcons.Mic, t("음성 대화", "Voice conversation"), Modifier.size(21.dp), tint = MiraPalette.Muted)
                }
            }
            FilledIconButton(onClick = send, enabled = state.acceptsChatMessage && (input.isNotBlank() || attachment != null),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = MiraPalette.Sage, contentColor = MiraPalette.Ink,
                    disabledContainerColor = MiraPalette.Panel, disabledContentColor = MiraPalette.Muted),
                modifier = Modifier.size(48.dp).testTag("send_button")) {
                val label = when {
                    redactingPhoto -> t("가리기 편집 열기", "Open redaction editor")
                    documentAttached -> t("첨부 문서 검토", "Review attached document")
                    state.busy -> t("추가 메시지 보내기", "Send follow-up")
                    else -> t("전송", "Send")
                }
                Icon(if (redactingPhoto || documentAttached) MiraIcons.Shield else MiraIcons.Send, label, Modifier.size(22.dp))
            }
        }
    }
    val counter: @Composable () -> Unit = {
        if (input.length >= 900) Text("${input.length} / 1000", Modifier.testTag("draft_counter"),
            style = MaterialTheme.typography.labelSmall,
            color = if (input.length == 1000) MiraPalette.Rose else MiraPalette.Muted)
    }
    Column(Modifier.fillMaxWidth().background(MiraPalette.Ink).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp)) {
        val echoTint = MiraPalette.Sage.copy(alpha = .55f)
        val echoBorder = if (!echo) Modifier else Modifier.testTag("glitch_composer_echo").drawBehind {
            drawRoundRect(echoTint, topLeft = Offset(3.dp.toPx(), (-3).dp.toPx()),
                cornerRadius = CornerRadius(6.dp.toPx()), size = size, style = Stroke(1.dp.toPx()))
        }
        Surface(modifier = echoBorder, color = MiraPalette.Elevated, border = BorderStroke(.5.dp,
            if (input.isBlank()) MiraPalette.Line else MiraPalette.Sage.copy(alpha = .45f)), shape = RoundedCornerShape(6.dp)) {
            Column(Modifier.fillMaxWidth().padding(4.dp)) {
                if (attachment != null) {
                    Row(Modifier.fillMaxWidth().padding(start = 12.dp).testTag("chat_attachment"),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (attachment is ChatAttachment.Photo) TerminalPhotoPreview(attachment.uri, t)
                        else Icon(MiraIcons.Shield, null, Modifier.size(18.dp), tint = MiraPalette.Sage)
                        Text(
                            if (documentAttached) t("보안 검토용 문서", "Document for secure review")
                            else t("개인정보 가리기용 사진", "Photo for redaction"),
                            Modifier.weight(1f), style = MaterialTheme.typography.labelMedium,
                        )
                        IconButton(onClick = onRemoveImage, modifier = Modifier.size(48.dp).testTag("chat_attachment_remove")) {
                            Icon(MiraIcons.Close, t("첨부 취소", "Remove attachment"), Modifier.size(18.dp))
                        }
                    }
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    if (largeText || maxWidth < 300.dp) {
                        Column {
                            editor(Modifier.fillMaxWidth().padding(horizontal = 12.dp))
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                tools()
                                Spacer(Modifier.weight(1f))
                                Box(Modifier.padding(horizontal = 4.dp)) { counter() }
                                actions()
                            }
                        }
                    } else {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                            tools()
                            Column(Modifier.weight(1f).align(Alignment.CenterVertically).padding(start = 4.dp, end = 6.dp)) {
                                editor(Modifier.fillMaxWidth())
                                counter()
                            }
                            actions()
                        }
                    }
                }
            }
        }
        attachmentFeedback?.let {
            Text(it, Modifier.padding(horizontal = 12.dp, vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
                color = MiraPalette.Muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}
