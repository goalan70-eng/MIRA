package com.aislebyte.mira.ui

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import android.os.SystemClock
import java.util.Locale
import kotlinx.coroutines.launch
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.text
import androidx.compose.ui.unit.dp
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
import android.view.WindowManager
import androidx.core.content.edit
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay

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
    val backupDeletionFailure by vm.backupDeletionFailure.collectAsStateWithLifecycle()
    val legacyForget by vm.legacyForget.collectAsStateWithLifecycle()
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
    var searchOpen by remember { mutableStateOf(false) }
    var searchInitialQuery by remember { mutableStateOf("") }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val drawerScope = rememberCoroutineScope()
    val roomIndex = requireNotNull(navigation.index)
    val roomPosition = roomIndex.rooms.indexOfFirst { it.id == roomIndex.activeId }
    val room = roomIndex.rooms[roomPosition]
    val screenAppContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val autoTitlePrefs = remember(screenAppContext) {
        screenAppContext.getSharedPreferences(com.aislebyte.mira.rooms.AUTO_TITLE_PREFERENCES,
            android.content.Context.MODE_PRIVATE)
    }
    // Keep the marker until the empty title is stored, so a failed save can be released later.
    fun releaseAutoTitle(id: String) {
        if (autoTitlePrefs.getBoolean(id, false)) rooms.rename(id, "") { saved ->
            if (saved) autoTitlePrefs.edit { remove(id) }
        }
    }
    var terminalOutputs by remember(room.id) { mutableStateOf(emptyList<TerminalOutputEntry>()) }
    var nextTerminalOutputId by remember(room.id) { mutableLongStateOf(1L) }
    var commandHistory by remember(room.id) { mutableStateOf(emptyList<String>()) }
    var historyCursor by remember(room.id) { mutableIntStateOf(-1) }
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
    var pendingCloudStory by remember { mutableStateOf(false) }
    val storyWindowInfo = LocalWindowInfo.current
    LaunchedEffect(pendingCloudStory, settingsPages.isEmpty()) {
        if (pendingCloudStory && settingsPages.isEmpty()) {
            withFrameNanos { }
            val focused = kotlinx.coroutines.withTimeoutOrNull(5_000L) {
                snapshotFlow { storyWindowInfo.isWindowFocused }.first { it }
            } == true
            pendingCloudStory = false
            if (focused) vm.requestCloud()
        }
    }
    var focusedMemoryId by remember { mutableStateOf<String?>(null) }
    var secureDocumentOpen by remember { mutableStateOf(false) }
    var reviewAcceptedShare by remember { mutableStateOf(false) }
    var initialReviewDocument by remember { mutableStateOf<Uri?>(null) }
    var documentSession by remember { mutableIntStateOf(0) }
    var voiceSheetOpen by rememberSaveable { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    var confirmDelete by remember { mutableStateOf(false) }
    var pendingClearDefault by remember { mutableStateOf(false) }
    LaunchedEffect(room.id, pendingClearDefault) {
        if (pendingClearDefault && room.id == DEFAULT_ROOM) {
            pendingClearDefault = false
            confirmDelete = true
        }
    }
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
    if (attachment is ChatAttachment.Photo) {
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
    LaunchedEffect(state.loaded, availability, checkingAi, state.data.stage, state.data.consent.appUsage, state.data.consent.horror, state.data.consent.cloudStory, state.data.intensity, state.demo) {
        if (state.loaded && (!checkingAi || state.demo)) vm.checkAiUsage()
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

    fun openSecureDocument(uri: Uri? = null, acceptedShare: Boolean = false) {
        hideComposerKeyboard()
        vm.stopVoice()
        reviewAcceptedShare = acceptedShare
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

    LaunchedEffect(appearance.terminalChat) {
        if (drawerState.isOpen) drawerState.close()
        if (!appearance.terminalChat) terminalOutputs = emptyList()
    }
    LaunchedEffect(drawerState.isOpen) {
        if (drawerState.isOpen) hideComposerKeyboard()
    }
    BackHandler(enabled = drawerState.isOpen) {
        drawerScope.launch { drawerState.close() }
    }

    fun appendTerminalOutput(command: String, lines: List<String>, isError: Boolean = false) {
        val entry = TerminalOutputEntry(nextTerminalOutputId++, command, lines, isError)
        terminalOutputs = (terminalOutputs + entry).takeLast(8)
    }

    fun executeTerminalCommand(raw: String): Boolean {
        val command = parseTerminalCommand(raw) ?: return false
        val displayCmd = raw.trim()
        if (command !is TerminalCommand.Unknown) {
            commandHistory = (commandHistory.filterNot { it == displayCmd } + displayCmd).takeLast(12)
            historyCursor = -1
        }
        input = ""
        attachmentFeedback = null
        when (command) {
            is TerminalCommand.Help -> appendTerminalOutput(displayCmd, formatTerminalHelp(t.ko, command.topic))
            TerminalCommand.Status -> appendTerminalOutput(displayCmd, formatTerminalStatus(state, availability, appearance, roomIndex, t))
            TerminalCommand.Summary -> {
                val visible = state.data.messages.filterNot { it.role == Role.MEMORY_SOURCE }
                if (visible.isEmpty()) {
                    appendTerminalOutput(displayCmd, listOf(t("요약할 대화가 아직 없어요.", "No messages to summarize yet.")))
                } else {
                    val snapshotMessages = state.data.messages
                    val snapshotMemories = state.data.memories
                    drawerScope.launch {
                        val aiSummary = vm.summarizeRoomOnDevice(snapshotMessages, t.ko)
                        val lines = if (aiSummary != null) {
                            formatOnDeviceSummary(aiSummary, t)
                        } else {
                            formatLocalConversationDigest(snapshotMessages, snapshotMemories, t)
                        }
                        appendTerminalOutput(displayCmd, lines)
                    }
                }
            }
            is TerminalCommand.Export -> {
                drawerScope.launch {
                    try {
                        when (command.action) {
                            TerminalExportAction.CREATE -> {
                                if (!state.data.consent.history && !state.data.consent.memory) {
                                    appendTerminalOutput(
                                        displayCmd,
                                        listOf(t("대화 저장과 기억 저장이 모두 꺼져 있어 백업을 만들지 않았어요. 설정 > 데이터 제어에서 먼저 켜 주세요.", "Chat and memory saving are both off, so no backup was created. Enable saving in Settings > Data controls first.")),
                                        isError = true,
                                    )
                                } else {
                                    val info = vm.exportEncryptedBackup(room.title)
                                    appendTerminalOutput(
                                        displayCmd,
                                        listOf(
                                            t("[암호화 로컬 백업 완료 · Android Keystore AES-GCM]", "[Encrypted local backup saved · Android Keystore AES-GCM]"),
                                            "${t("파일", "file")}     : ${info.fileName} (${info.sizeBytes} B)",
                                            "${t("내용", "contents")} : ${t("메시지 ${info.messageCount}건 · 기억 ${info.memoryCount}건", "${if (info.messageCount == 1) "1 message" else "${info.messageCount} messages"} · ${if (info.memoryCount == 1) "1 memory" else "${info.memoryCount} memories"}")}",
                                            t("앱 전용 비백업 저장소에 암호화 보관되며 외부로 전송되지 않아요.", "Encrypted and stored locally in private app storage (excluded from cloud backups). Never leaves this device."),
                                        ),
                                    )
                                }
                            }
                            TerminalExportAction.LIST -> {
                                val backups = vm.listEncryptedBackups()
                                appendTerminalOutput(displayCmd, formatBackupList(backups, t))
                            }
                            TerminalExportAction.VIEW -> {
                                val backups = vm.listEncryptedBackups()
                                val target = backups.getOrNull(command.index - 1)
                                if (target == null) {
                                    appendTerminalOutput(
                                        displayCmd,
                                        listOf(t("조회할 암호화 백업이 없어요. /export list 로 목록을 확인하세요.", "No encrypted backup found at #${command.index}. Run /export list.")),
                                        isError = true,
                                    )
                                } else {
                                    val decrypted = vm.readEncryptedBackup(target.fileName)
                                    appendTerminalOutput(displayCmd, formatDecryptedBackup(decrypted, t))
                                }
                            }
                            TerminalExportAction.CLEAR -> {
                                val removed = vm.clearEncryptedBackups()
                                appendTerminalOutput(
                                    displayCmd,
                                    listOf(
                                        if (removed > 0) t("이 방의 암호화 로컬 백업 ${removed}건을 삭제했어요.", "Removed $removed encrypted local ${if (removed == 1) "backup" else "backups"} for this chat.")
                                        else t("삭제할 암호화 로컬 백업이 없어요.", "No encrypted local backups to remove."),
                                    ),
                                )
                            }
                        }
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        appendTerminalOutput(
                            displayCmd,
                            listOf(t("암호화 로컬 백업을 처리하지 못했어요.", "Couldn't process the encrypted local backup.")),
                            isError = true,
                        )
                    }
                }
            }
            is TerminalCommand.MemoryListOrOpen -> {
                if (command.listOnly) {
                    appendTerminalOutput(displayCmd, formatTerminalMemories(state.data.memories, t))
                } else {
                    hideComposerKeyboard()
                    vm.stopVoice()
                    settingsPages = listOf(SettingsPage.HOME, SettingsPage.MEMORIES)
                }
            }
            is TerminalCommand.Clear -> {
                if (command.clearChat) {
                    hideComposerKeyboard()
                    confirmDelete = true
                } else {
                    terminalOutputs = emptyList()
                }
            }
            is TerminalCommand.Rooms -> {
                if (command.openDialog) {
                    hideComposerKeyboard()
                    drawerScope.launch { drawerState.open() }
                } else {
                    appendTerminalOutput(displayCmd, formatTerminalRooms(roomIndex, t))
                }
            }
            is TerminalCommand.NewRoom -> {
                if (roomIndex.rooms.size >= MAX_ROOMS) {
                    appendTerminalOutput(
                        displayCmd,
                        listOf(t("대화방은 최대 12개까지 만들 수 있어요.", "You can create up to 12 chats.")),
                        isError = true,
                    )
                } else {
                    hideComposerKeyboard()
                    rooms.create(vm, command.title)
                }
            }
            is TerminalCommand.SwitchRoom -> {
                val target = command.target.trim()
                val byIndex = target.toIntOrNull()?.let { idx -> roomIndex.rooms.getOrNull(idx - 1) }
                val byName = if (byIndex != null) null else roomIndex.rooms.withIndex().firstOrNull { (idx, item) ->
                    roomLabel(item, idx, t).contains(target, ignoreCase = true)
                }?.value
                val matched = byIndex ?: byName
                if (matched == null) {
                    appendTerminalOutput(
                        displayCmd,
                        listOf(t("'$target' 대화방을 찾지 못했어요. /rooms 로 목록을 확인하세요.", "Chat '$target' not found. Run /rooms to list chats.")),
                        isError = true,
                    )
                } else if (matched.id == room.id) {
                    appendTerminalOutput(displayCmd, listOf(t("이미 해당 대화방에 있어요.", "Already in that chat.")))
                } else {
                    hideComposerKeyboard()
                    rooms.select(matched.id, vm)
                }
            }
            is TerminalCommand.RenameRoom -> {
                val nextTitle = command.title.trim()
                if (nextTitle.isEmpty()) {
                    appendTerminalOutput(displayCmd, listOf(t("사용법: /rename <새 이름>", "Usage: /rename <new title>")), isError = true)
                } else {
                    rooms.rename(room.id, nextTitle) { saved ->
                        if (saved) {
                            autoTitlePrefs.edit { remove(room.id) }
                            appendTerminalOutput(displayCmd, listOf(t("대화방 이름을 '${nextTitle.take(48)}'로 바꿨어요.", "Renamed chat to '${nextTitle.take(48)}'.")))
                        } else appendTerminalOutput(displayCmd, listOf(t("대화방 이름을 저장하지 못했어요.", "Couldn't save the chat name.")), isError = true)
                    }
                }
            }
            is TerminalCommand.Search -> {
                hideComposerKeyboard()
                searchInitialQuery = command.query
                searchOpen = true
            }
            TerminalCommand.Document -> openSecureDocument()
            TerminalCommand.RedactPhoto -> pickAttachment { redactPhoto.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
            TerminalCommand.ShareFilter -> {
                hideComposerKeyboard()
                vm.stopVoice()
                settingsPages = listOf(SettingsPage.HOME, SettingsPage.SHARE_FILTER)
            }
            TerminalCommand.DuplicatePhotos -> {
                hideComposerKeyboard()
                vm.stopVoice()
                duplicatePhotos = DuplicatePhotoState()
            }
            TerminalCommand.PersonPhotos -> {
                hideComposerKeyboard()
                vm.stopVoice()
                personPhotos = PersonPhotoCleanupState()
            }
            is TerminalCommand.Captures -> openCaptures(command.query)
            is TerminalCommand.PhotoQuiz -> openPhotoQuiz(command.count)
            is TerminalCommand.MiniGame -> {
                hideComposerKeyboard()
                vm.stopVoice()
                gameTheme = command.theme
            }
            TerminalCommand.Relay -> {
                hideComposerKeyboard()
                vm.stopVoice()
                relayEditor = com.aislebyte.mira.sharing.RelayEditor()
            }
            TerminalCommand.Voice -> {
                hideComposerKeyboard()
                voiceSheetOpen = true
            }
            TerminalCommand.SwitchToChatbot -> {
                hideComposerKeyboard()
                vm.setTerminalChat(false)
            }
            is TerminalCommand.Mode -> {
                val arg = command.arg?.lowercase(Locale.ROOT)
                when (arg) {
                    null -> appendTerminalOutput(
                        displayCmd,
                        listOf(
                            "${t("현재 모드", "Current")}: ${t.modeTitle(state.data.chatMode)} · ${if (state.demo) t("스크립트 데모", "Scripted demo") else t("기기 AI", "On-device AI")}",
                            t("사용법: /mode normal | glitch | ai | demo", "Usage: /mode normal | glitch | ai | demo"),
                        ),
                    )
                    "normal", "일반" -> {
                        vm.setChatMode(ChatMode.NORMAL)
                        appendTerminalOutput(displayCmd, listOf(t("대화 모드를 일반으로 전환했어요.", "Switched chat mode to normal.")))
                    }
                    "glitch", "글리치" -> {
                        vm.setChatMode(ChatMode.GLITCH)
                        appendTerminalOutput(displayCmd, listOf(t("대화 모드를 글리치로 전환했어요.", "Switched chat mode to glitch.")))
                    }
                    "ai", "local", "기기" -> {
                        vm.setDemo(false)
                        appendTerminalOutput(displayCmd, listOf(t("기기 내 AI 모드로 전환했어요 (ONLY_ON_DEVICE).", "Switched to on-device AI (local only).")))
                    }
                    "demo", "데모" -> {
                        vm.setDemo(true)
                        appendTerminalOutput(displayCmd, listOf(t("스크립트 데모 모드로 전환했어요 (고정 대사 · 실제 AI 추론 아님).", "Switched to scripted demo mode (preset dialogue · no AI inference).")))
                    }
                    else -> appendTerminalOutput(displayCmd, listOf(t("사용법: /mode normal | glitch | ai | demo", "Usage: /mode normal | glitch | ai | demo")), isError = true)
                }
            }
            is TerminalCommand.Theme -> {
                val arg = command.arg?.lowercase(Locale.ROOT)
                if (arg == null || arg == "list") {
                    val current = appearance.editorTheme?.name?.lowercase(Locale.ROOT) ?: "default"
                    appendTerminalOutput(
                        displayCmd,
                        listOf(
                            "${t("현재 테마", "Current theme")}: $current",
                            "${t("선택 가능", "Available")}: default, dark, light, midnight, green, contrast",
                            t("예시: /theme green", "Example: /theme green"),
                        ),
                    )
                } else {
                    val (matched, theme) = parseTerminalThemeArg(arg)
                    if (!matched) {
                        appendTerminalOutput(
                            displayCmd,
                            listOf(t("알 수 없는 테마 '$arg'. 사용 가능: default, dark, light, midnight, green, contrast", "Unknown theme '$arg'. Available: default, dark, light, midnight, green, contrast")),
                            isError = true,
                        )
                    } else {
                        vm.setEditorTheme(theme)
                        val label = theme?.name?.lowercase(Locale.ROOT) ?: "default"
                        appendTerminalOutput(displayCmd, listOf(t("터미널 테마를 '$label'로 변경했어요.", "Changed terminal theme to '$label'.")))
                    }
                }
            }
            is TerminalCommand.SetLanguage -> {
                val arg = command.arg?.lowercase(Locale.ROOT)
                when (arg) {
                    null -> appendTerminalOutput(
                        displayCmd,
                        listOf(
                            "${t("현재 언어", "Current language")}: ${if (state.data.language == Language.KO) "ko" else "en"}",
                            t("사용법: /lang ko | en", "Usage: /lang ko | en"),
                        ),
                    )
                    "ko", "kr", "korean", "한국어" -> {
                        if (BuildConfig.COMPETITION_ENGLISH) {
                            appendTerminalOutput(displayCmd, listOf("This edition is English-only."), isError = true)
                        } else {
                            vm.changeLanguage(Language.KO) {
                                appendTerminalOutput(displayCmd, listOf("언어를 한국어(ko)로 변경했어요."))
                            }
                        }
                    }
                    "en", "english", "영어" -> {
                        vm.changeLanguage(Language.EN) {
                            appendTerminalOutput(displayCmd, listOf("Switched language to English (en)."))
                        }
                    }
                    else -> appendTerminalOutput(displayCmd, listOf(t("사용법: /lang ko | en", "Usage: /lang ko | en")), isError = true)
                }
            }
            is TerminalCommand.OpenSettings -> {
                hideComposerKeyboard()
                vm.stopVoice()
                settingsPages = if (command.page == SettingsPage.HOME) listOf(SettingsPage.HOME)
                else listOf(SettingsPage.HOME, command.page)
            }
            TerminalCommand.Recover -> {
                vm.stopEffect()
                appendTerminalOutput(displayCmd, listOf(t("화면을 기본 상태로 즉시 복구했어요.", "Restored to normal immediately.")))
            }
            TerminalCommand.Exit -> exit()
            is TerminalCommand.Unknown -> appendTerminalOutput(
                displayCmd,
                listOf(t("mira: 알 수 없는 명령어 '${command.rawCommand}'. /help 로 목록을 확인하세요.", "mira: unknown command '${command.rawCommand}'. Type /help for commands.")),
                isError = true,
            )
        }
        return true
    }

    fun send() {
        if (appearance.terminalChat && attachment == null && state.loaded && executeTerminalCommand(input)) return
        if (!state.acceptsChatMessage) return
        val text = input
        val document = attachment as? ChatAttachment.Document
        val image = attachment as? ChatAttachment.Photo
        val requestedLanguage = if (attachment == null) requestedTerminalLanguage(text) else null
        if (requestedLanguage != null) {
            hideComposerKeyboard()
            if (BuildConfig.COMPETITION_ENGLISH && requestedLanguage != Language.EN) {
                attachmentFeedback = "This edition is English-only."
            } else vm.changeLanguage(requestedLanguage) {
                if (input == text) input = ""
                attachmentFeedback = if (requestedLanguage == Language.KO) "이제 한국어로 대화해요." else "We'll chat in English."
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
        if (tool == ChatToolRequest.DUPLICATE_PHOTOS || tool == ChatToolRequest.PERSON_PHOTOS) {
            hideComposerKeyboard()
            vm.stopVoice()
            input = ""
            attachmentFeedback = null
            if (tool == ChatToolRequest.PERSON_PHOTOS) personPhotos = PersonPhotoCleanupState()
            else duplicatePhotos = DuplicatePhotoState()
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
            ChatToolRequest.PERSON_PHOTOS, ChatToolRequest.DUPLICATE_PHOTOS, ChatToolRequest.DOCUMENT, null -> null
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
        } else if (com.aislebyte.core.isPocketGameRequest(text)) {
            hideComposerKeyboard()
            vm.stopVoice()
            input = ""
            attachmentFeedback = null
            gameTheme = text.trim()
        } else {
            historyStartId = null
            val shouldAutoTitle = state.data.consent.history && room.id != DEFAULT_ROOM && room.title == null &&
                chatMessages.none { it.role == Role.USER }
            val candidateTitle = if (shouldAutoTitle) autoRoomTitleFromMessage(text) else null
            vm.send(text) {
                if (input == text) input = ""
                if (candidateTitle != null) {
                    val titledRoom = room.id
                    rooms.rename(titledRoom, candidateTitle) { saved ->
                        if (saved) autoTitlePrefs.edit { putBoolean(titledRoom, true) }
                    }
                }
            }
        }
    }
    // Waits for the room list to be idle; a failed save is retried after the next successful change.
    LaunchedEffect(room.id, room.title, state.loaded, state.data.consent.history, navigation.working, navigation.failed) {
        if (state.loaded && !state.data.consent.history && room.id != DEFAULT_ROOM && room.title != null &&
            !navigation.working && !navigation.failed) releaseAutoTitle(room.id)
    }
    MiraTheme(appearance) {
        Box(Modifier.fillMaxSize()) {
        if (!portrait.loaded && portrait.notice != com.aislebyte.mira.avatar.AvatarNotice.STORAGE_FAILED) {
            Box(Modifier.fillMaxSize().background(MiraPalette.Ink), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else if (portrait.needsOnboarding && vm.needsGreeting.value && state.loaded) {
            TerminalGreeting(vm.greetingPending.value, vm::completeFirstRunSetup)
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
        val available = settingsPages.isEmpty() && !drawerState.isOpen && !voiceSheetOpen && !reducedMotion &&
            !menuState.value && LocalWindowInfo.current.isWindowFocused
        SideEffect { vm.updateSceneDrafting(if (available) input.isNotEmpty() else null) }
        DisposableEffect(vm) { onDispose { vm.updateSceneDrafting(null) } }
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
        val fraction = if (!available) 0f else if (directedScene) moment.progress else illusionProgress(illusion, state.effect?.envelope?.id, 900L)
        val lastReply = state.effect?.targetMessageId ?: state.data.messages.lastOrNull { it.role == Role.MIRA }?.id
        val mirror = remember(illusion, state.data.messages) {
            if (illusion == SceneEffect.STYLE_ECHO) punctuationEcho(state.data.messages.asReversed()
                .asSequence().filter { it.role == Role.USER }.take(6).map { it.text }.toList()) else null
        }
        val older = remember(illusion, state.data.messages, lastReply, state.data.consent.history) {
            if (state.data.consent.history && illusion == SceneEffect.HISTORY_REWRITE) state.data.messages.takeWhile { it.id != lastReply }.lastOrNull { it.role == Role.MIRA }?.id else null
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
        val layers = if (available && directedScene) horrorFrame.layers.filter { it.enabled(input.isNotEmpty()) } else emptyList()
        val route = horrorFrame.routeLeg?.takeIf { available && directedScene && it.condition.matches(input.isNotEmpty()) &&
            (!it.last || fraction < 1f) }
        val anchors = if (route != null || layers.any { it.op == LayerOp.CURSOR })
            remember(room.id, state.effect?.envelope?.id) { SceneAnchors() } else null
        val visibleRoute = route?.takeIf { anchors != null && it.from in anchors.points && it.to in anchors.points }
        val landing = visibleRoute?.arrivalLayer()
        val visibleLayers = if (landing != null) layers + landing else layers
        val stagedFrame = if (horrorFrame.layers == visibleLayers) horrorFrame else horrorFrame.copy(layers = visibleLayers)
        val returning = rememberReturnPulse(room.id, textGlitches && horrorOptions.atmosphere && lastReply != null &&
            settingsPages.isEmpty() && !drawerState.isOpen && !voiceSheetOpen && !state.busy && state.effect == null)
        if (available && horrorOptions.sound && voice.phase == VoicePhase.IDLE) {
            val sound = if (directedScene && state.directorPreferences.sound && !moment.faceOnly &&
                horrorFrame.face != null) state.effect?.envelope?.proposal?.scene?.steps?.find { it.effect == directedStep }?.sound else null
            IllusionSound(sound ?: illusion)
        }
        val drawerGesturesEnabled = settingsPages.isEmpty() && !searchOpen &&
            !voiceSheetOpen && !secureDocumentOpen && redaction == null && duplicatePhotos == null &&
            personPhotos == null && captureQuestion == null && gameTheme == null && !photoQuizOpen &&
            relayEditor == null && settingSuggestions == null && selectedSources.isEmpty() && !confirmDelete
        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = drawerGesturesEnabled,
            drawerContent = {
                val isDark = MiraPalette.Dark
                ChatHistoryDrawerContent(
                    t = t,
                    state = navigation,
                    currentConsent = state.data.consent.takeIf { state.loaded },
                    isOpen = drawerState.isOpen,
                    terminal = appearance.terminalChat,
                    isDark = isDark,
                    onSelect = { id ->
                        drawerScope.launch { drawerState.close() }
                        rooms.select(id, vm)
                    },
                    onCreate = {
                        drawerScope.launch { drawerState.close() }
                        rooms.create(vm)
                    },
                    onRename = { id, newTitle ->
                        rooms.rename(id, newTitle) { saved -> if (saved) autoTitlePrefs.edit { remove(id) } }
                    },
                    onDelete = { id -> rooms.delete(id, vm) },
                    onClearDefault = {
                        drawerScope.launch { drawerState.close() }
                        if (room.id == DEFAULT_ROOM) {
                            confirmDelete = true
                        } else {
                            pendingClearDefault = true
                            rooms.select(DEFAULT_ROOM, vm)
                        }
                    },
                    onSearch = {
                        drawerScope.launch { drawerState.close() }
                        searchInitialQuery = ""
                        searchOpen = true
                    },
                    onToggleDarkMode = if (!appearance.terminalChat) {
                        {
                            vm.setChatPalette(!isDark)
                        }
                    } else null,
                    onToggleTerminal = {
                        drawerScope.launch { drawerState.close() }
                        vm.setTerminalChat(!appearance.terminalChat)
                    },
                    onOpenSettings = {
                        drawerScope.launch { drawerState.close() }
                        settingsPages = listOf(SettingsPage.HOME)
                    },
                    onClose = { drawerScope.launch { drawerState.close() } },
                )
            },
        ) {
        Box(Modifier.fillMaxSize().background(MiraPalette.Ink), contentAlignment = Alignment.TopCenter) {
            val activeScene = state.effect
            val onStrokeDrawn: ((LayerCue) -> Unit)? = if (available && activeScene != null && directedStep != null)
                { cue -> activeScene.markStrokeDrawn(directedStep, cue) } else null
            CompositionLocalProvider(LocalSceneAnchors provides anchors, LocalDrawnStroke provides onStrokeDrawn) {
            val terminalWindowFrame = if (appearance.terminalChat) {
                Modifier
                    .padding(horizontal = 6.dp, vertical = 4.dp)
                    .border(
                        width = 1.dp,
                        color = MiraPalette.Line.copy(alpha = .85f),
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(4.dp),
                    )
            } else Modifier
            Column(Modifier.widthIn(max = 720.dp).fillMaxSize().safeDrawingPadding().imePadding().then(terminalWindowFrame)) {
                ChatHeader(state, avatar, stagedFrame, availability, t, accent, vm::setDemo, title,
                    {
                        keyboard?.hide(); focus.clearFocus()
                        drawerScope.launch { drawerState.open() }
                    },
                    {
                        keyboard?.hide(); focus.clearFocus(); settingsPages = listOf(SettingsPage.HOME)
                    }, exit, glitch, menuState, fraction,
                    onNewChat = if (!appearance.terminalChat && roomIndex.rooms.size < MAX_ROOMS && !navigation.working) {
                        { hideComposerKeyboard(); rooms.create(vm) }
                    } else null)
                HorizontalDivider(
                    thickness = if (appearance.terminalChat) 1.dp else .5.dp,
                    color = MiraPalette.Line.copy(alpha = if (appearance.terminalChat) .9f else .35f),
                )
                if(!portrait.loaded && portrait.notice==com.aislebyte.mira.avatar.AvatarNotice.STORAGE_FAILED) {
                    Row(Modifier.fillMaxWidth().background(MiraPalette.Panel).padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically) {
                        Text(t("외형을 불러오지 못했어요.","Couldn't load MIRA's avatar."),Modifier.weight(1f),style=MaterialTheme.typography.bodySmall)
                        TextButton(onClick=vm::retryAvatarLoad,modifier=Modifier.testTag("avatar_retry_load_inline")) { Text(t("다시 불러오기","Retry")) }
                    }
                }
                if (state.effect != null) {
                    Row(Modifier.fillMaxWidth().background(MiraPalette.Panel).padding(start = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(MiraIcons.Spark, null, Modifier.size(15.dp), tint = MiraPalette.Rose)
                        val origin = if (state.effect?.envelope?.trigger == EventTrigger.APP_USAGE) t("사용량 기반 · ", "Usage-based · ") else ""
                        Text(origin + if (state.effect?.envelope?.source == StorySource.SCRIPTED_DEMO) {
                            if (directedScene) t("모의 자동 연출 · 실제 AI 추론 아님", "Simulated scene · no AI inference") else t("스크립트 데모 이야기 · 허구의 연출", "Scripted demo story · fictional effect")
                        } else if (state.effect?.envelope?.source == StorySource.LOCAL_RULES) {
                            t("기기 내 규칙으로 선택한 장면", "Scene chosen by on-device rules")
                        } else {
                            if (directedScene) t("클라우드 설계 · Nano 재생 · 허구의 연출", "Cloud-planned, on-device playback · fictional effect") else t("클라우드 제안 이야기 · 허구의 연출", "Cloud scene · fictional effect")
                        }, Modifier.weight(1f).padding(start = 8.dp).testTag("story_source_${state.effect?.envelope?.source?.name}"), style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { vm.stopEffect() }, modifier = Modifier.testTag("stop_effect")) { Text(t("즉시 복구", "Recover now")) }
                    }
                }
                val unanswered = retryTarget?.takeIf { it.previousReplyId == null }
                if (state.notice != Notice.READY || !state.loaded || unanswered != null) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                        if (!state.loaded && state.notice == Notice.READY) {
                            Text(t("대화를 준비하고 있어요…", "Preparing your chat…"),
                                style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
                        } else if (state.notice != Notice.READY) {
                            Text(noticeLabel(state.notice, t), style = MaterialTheme.typography.bodySmall,
                                color = if (state.notice == Notice.FAILED) MiraPalette.Rose else MiraPalette.Muted)
                        }
                        if (!state.loaded && state.notice != Notice.READY) {
                            TextButton(onClick = vm::retryOpen) { Text(t("저장소 다시 열기", "Reopen storage")) }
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
                LaunchedEffect(listState, historyStart == null, jumpedMessageId, messages.lastOrNull()?.id) {
                    if (historyStart == null && jumpedMessageId != null && jumpedMessageId == messages.lastOrNull()?.id) {
                        snapshotFlow { listState.layoutInfo.viewportSize.height }
                            .distinctUntilChanged()
                            .collect {
                                val targetIndex = messages.lastIndex
                                if (targetIndex >= 0) listState.scrollToItem(targetIndex)
                            }
                    }
                }
                // Respond to reply replacement as well as appended turns. Scroll outside the measure pass.
                LaunchedEffect(messages.lastOrNull()?.id, terminalOutputs.lastOrNull()?.id, keyboardVisible, showPreparing, reducedMotion, historyStart == null) {
                    val total = messages.size + terminalOutputs.size
                    if (total > 0 && historyStart == null && destination == null && jumpedMessageId != messages.lastOrNull()?.id) {
                        // A new turn can arrive before the latest search hit's highlight expires.
                        jumpedMessageId = null
                        val last = total - 1 + if (showPreparing) 1 else 0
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
                        LazyColumn(Modifier.weight(1f).fillMaxWidth().nestedScroll(historyScroll)
                            .sceneLayers(LayerTarget.FIELD, visibleLayers, fraction).testTag("conversation_list"), state = listState,
                            contentPadding = PaddingValues(
                                start = if (appearance.terminalChat) 14.dp else 18.dp,
                                end = if (appearance.terminalChat) 14.dp else 18.dp,
                                top = if (appearance.terminalChat) 14.dp else 18.dp,
                                bottom = 14.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(if (appearance.terminalChat) 14.dp else 20.dp)) {
                            if (messages.isEmpty() && terminalOutputs.isEmpty()) item("welcome") {
                                val welcomeSize = if (!compact && roomy && !state.busy) Modifier.fillParentMaxHeight(.85f) else Modifier
                                Box(welcomeSize.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                    ChatWelcome(t, compact, state.loaded && input.isBlank() && attachment == null,
                                        pickPhoto = { pickAttachment { redactPhoto.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) } },
                                        fillDraft = { input = it },
                                        reviewDocument = { openSecureDocument() },
                                        runCommand = { executeTerminalCommand(it) })
                                }
                            }
                            items(messages, key = { it.id }) { message ->
                                val retry = retryTarget?.takeIf { it.previousReplyId == message.id }?.let { target ->
                                    { vm.retryReply(target) }
                                }
                                val sources = if (message.memorySourceIds.isEmpty()) emptyList() else state.data.memorySourcesFor(message)
                                ChatMessage(message, state, stagedFrame, t,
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
                            items(terminalOutputs, key = { "term_${it.id}" }) { entry ->
                                TerminalCommandBlock(entry, t) { terminalOutputs = emptyList() }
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
                        val jumpLatest = {
                            jumpedMessageId = null
                            historyStartId = null
                            visibleCount = pageSize
                        }
                        if (appearance.terminalChat) {
                            OutlinedButton(
                                onClick = jumpLatest,
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(2.dp),
                                border = androidx.compose.foundation.BorderStroke(.5.dp, MiraPalette.Line.copy(alpha = .85f)),
                                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 8.dp)
                                    .testTag("scroll_to_latest"),
                                colors = ButtonDefaults.outlinedButtonColors(containerColor = MiraPalette.Elevated,
                                    contentColor = MiraPalette.Text),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Icon(MiraIcons.Chevron, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    t("최신 메시지", "Latest messages"),
                                    fontFamily = terminalFontFamily(appearance),
                                )
                            }
                        } else {
                            Surface(
                                onClick = jumpLatest,
                                shape = androidx.compose.foundation.shape.CircleShape,
                                color = MiraPalette.Card,
                                contentColor = MiraPalette.Text,
                                shadowElevation = 2.dp,
                                border = androidx.compose.foundation.BorderStroke(.5.dp, MiraPalette.Line),
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 10.dp)
                                    .size(40.dp)
                                    .testTag("scroll_to_latest"),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(MiraIcons.Chevron, t("최신 메시지", "Latest messages"), Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
                if (illusion == SceneEffect.FALSE_DISMISS) PhantomDismiss(fraction, t)
                VoiceActivityBar(voice.phase, t.ko, vm::stopVoice, Modifier.padding(horizontal = 16.dp), "voice_chat_stop", "voice_chat_phase")
                if (state.loaded && !state.demo && !state.busy && state.effect == null) {
                    val pending = retryTarget?.takeIf { it.previousReplyId == null }
                    val offerDemo = pending != null || state.data.messages.none { it.role == Role.MIRA }
                    ChatAiReadiness(availability, checkingAi, t, vm::downloadModel, vm::refreshAvailability,
                        diagnostics = {
                            keyboard?.hide()
                            focus.clearFocus()
                            settingsPages = listOf(SettingsPage.DIAGNOSTICS)
                        },
                        demo = if (offerDemo) ({ vm.tryChatDemo(pending) }) else null,
                        unanswered = pending != null,
                        replyFailed = pending != null && state.notice == Notice.FAILED,
                        redactPhoto = { pickAttachment { redactPhoto.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) } },
                        reviewDocument = { openSecureDocument() },
                        duplicatePhotos = { hideComposerKeyboard(); vm.stopVoice(); duplicatePhotos = DuplicatePhotoState() })
                }
                if (state.loaded && state.effect == null && vm.breakupPhotoOffer.value) {
                    Surface(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("breakup_photo_offer"),
                        shape = MaterialTheme.shapes.medium,
                        color = MiraPalette.Panel,
                        contentColor = MiraPalette.Text,
                    ) {
                        Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(t("원하면 함께 찍은 사진을 정리할 수 있어요.", "If you want, you can review photos taken with someone."),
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
                    onPersonPhotos = { hideComposerKeyboard(); vm.stopVoice(); personPhotos = PersonPhotoCleanupState() },
                    onRunCommand = { executeTerminalCommand(it) },
                    hasCommandHistory = commandHistory.isNotEmpty(),
                    onRecallHistory = {
                        if (commandHistory.isNotEmpty()) {
                            historyCursor = if (historyCursor <= 0) commandHistory.lastIndex else historyCursor - 1
                            input = commandHistory[historyCursor]
                        }
                    },
                    onRemoveImage = {
                        attachment = null
                        attachmentFeedback = null
                    },
                )
            }
            }
            LayerCursors(anchors, layers, fraction, accent, Modifier.matchParentSize(), visibleRoute)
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
                    requestCloud = {
                        focusedMemoryId = null
                        settingsPages = emptyList()
                        pendingCloudStory = true
                    },
                    deleteAll = { confirmDelete = true },
                    draft = input,
                    useVoiceDraft = { input = it; settingsPages = emptyList() },
                    focusedMemoryId = focusedMemoryId,
                )
            }
            if (searchOpen) {
                ConversationSearchDialog(t, rooms, roomIndex, state.data.revision.consent, initialQuery = searchInitialQuery, onSelect = { hit ->
                    searchOpen = false
                    searchInitialQuery = ""
                    hideComposerKeyboard()
                    rooms.openSavedMessage(hit, vm)
                }) { searchOpen = false; searchInitialQuery = "" }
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
            if (legacyForget != null) AlertDialog(
                onDismissRequest = { vm.confirmLegacyForget(false) },
                title = { Text(t("이 방의 백업도 모두 삭제할까요?", "Delete all backups for this chat?")) },
                text = { Text(t("예전 백업에는 수정 전 기억이 남아 있을 수 있어요. 백업을 지우면 백업에만 있는 대화도 지워져요.", "Older backups may keep earlier versions of this memory. Deleting them also removes chats stored only there.")) },
                confirmButton = { TextButton(onClick = { vm.confirmLegacyForget(true) }) { Text(t("백업과 기억 삭제", "Delete backups and memory")) } },
                dismissButton = { TextButton(onClick = { vm.confirmLegacyForget(false) }) { Text(t("취소", "Cancel")) } },
            )
            backupDeletionFailure?.let { failure ->
                AlertDialog(
                    onDismissRequest = vm::dismissBackupDeletionFailure,
                    title = { Text(t("암호화 백업을 지우지 못했어요", "Couldn't erase encrypted backups")) },
                    text = {
                        Text(when (failure) {
                            BackupDeletionFailure.MEMORY -> t(
                                "백업 정리를 마치지 못해 앱에서 이 기억을 삭제하지 않았어요. 기억 목록에서 다시 시도해 주세요.",
                                "The memory remains in the app because backup cleanup could not finish. Try again from the memories list.",
                            )
                            BackupDeletionFailure.CONSENT -> t(
                                "백업 정리를 마치지 못했어요. 정리가 진행 중이면 이 방의 백업을 열거나 만들 수 없어요.",
                                "Backup cleanup couldn't finish. Backup access stays blocked while cleanup is pending.",
                            )
                            BackupDeletionFailure.CORRECTION -> t(
                                "백업 정리를 마치지 못해 기억을 수정하지 않았어요. 수정 창의 입력은 유지돼요.",
                                "The memory wasn't changed because backup cleanup could not finish. Your edit stays in the editor.",
                            )
                            BackupDeletionFailure.ROOM -> t(
                                "백업을 모두 삭제하지 못해 앱에서 대화와 기억을 지우지 않았어요. 모두 삭제를 다시 시도해 주세요.",
                                "The chat and memories remain in the app because some backups couldn't be removed. Try Delete everything again.",
                            )
                        }, modifier = Modifier.testTag("backup_deletion_error"))
                    },
                    confirmButton = {
                        if (failure == BackupDeletionFailure.CONSENT) {
                            TextButton(onClick = vm::retryBackupCleanup) { Text(t("다시 시도", "Retry")) }
                        } else TextButton(onClick = vm::dismissBackupDeletionFailure) { Text(t("확인", "OK")) }
                    },
                    dismissButton = if (failure != BackupDeletionFailure.ROOM) {
                        {
                            TextButton(
                                onClick = vm::clearCorruptedBackupsAndResume,
                                modifier = Modifier.testTag("backup_clear_recovery"),
                            ) {
                                Text(t("이 방 백업 모두 지우기", "Erase chat backups"))
                            }
                        }
                    } else null,
                )
            }
            if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false }, icon = { Icon(MiraIcons.Trash, null, tint = MiraPalette.Rose) },
                title = { Text(t("이 방의 대화를 지울까요?", "Clear this chat?")) },
                text = { Text(t("이 방의 암호화 백업, 대화, 연결된 기억을 삭제해요. 진행 중인 답변은 취소돼요. 이 작업은 되돌릴 수 없어요.", "Delete this chat's encrypted backups, messages, and linked memories, and cancel active replies. This can't be undone.")) },
                confirmButton = { TextButton(onClick = {
                    input = ""; attachment = null; attachmentFeedback = null; terminalOutputs = emptyList()
                    val clearedRoom = room.id
                    vm.clear { releaseAutoTitle(clearedRoom) }; confirmDelete = false
                }, colors = ButtonDefaults.textButtonColors(contentColor = MiraPalette.Rose)) { Text(t("모두 삭제", "Delete everything")) } },
                dismissButton = { TextButton(onClick = { confirmDelete = false }, modifier = Modifier.testTag("delete_all_cancel")) { Text(t("돌아가기", "Go back")) } })
            }
        }
        }
        }
        }
        if (LocalAppearanceSettings.current.terminalChat) TerminalLanguageSweep(vm.languageSweep.intValue, reducedMotion, Modifier.matchParentSize())
        }
        gameTheme?.let { theme ->
            key(vm, theme) { PocketGamePanel(theme, t, vm::gameText,
                cloudCreate = if (vm.cloudGamesConfigured) vm::createCloudGame else null) { gameTheme = null } }
        }
        if (photoQuizOpen) PhotoQuizPanel(t, vm.photoQuizProgress, vm.viewModelScope, vm::closePhotoQuiz,
            suggestRules = if (vm.cloudGamesConfigured) vm::suggestPhotoQuizRules else null)
        captureQuestion?.let { query ->
            CaptureLibraryPanel(vm.captureLibrary, query.takeIf { it.isNotEmpty() }, t, vm::suggestCaptureTerms, suggestRedactions = vm::suggestScreenshotRedactions) { captureQuestion = null }
        }
        duplicatePhotos?.let { editor ->
            DuplicatePhotoPanel(t, editor, vm.viewModelScope) {
                duplicatePhotos = null
            }
        }
        if (secureDocumentOpen) key(documentSession) {
            SecureDocumentPanel(t.ko, initialReviewDocument, { initialReviewDocument = null }, reviewAcceptedShare) {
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
                            openSecureDocument(file.uri, acceptedShare = true)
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
