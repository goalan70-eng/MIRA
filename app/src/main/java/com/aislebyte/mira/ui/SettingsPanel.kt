package com.aislebyte.mira.ui

import com.aislebyte.mira.avatar.HORROR_CANDIDATES
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.view.WindowInsetsController
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aislebyte.core.*
import com.aislebyte.mira.BuildConfig
import com.aislebyte.mira.R
import com.aislebyte.mira.MiraViewModel
import com.aislebyte.mira.appearance.AppearancePolicy
import com.aislebyte.mira.horror.HorrorTextStyle
import com.aislebyte.mira.diagnostics.DeviceDiagnosticsContent
import com.aislebyte.mira.documents.SecureDocumentPanel

internal enum class SettingsPage(val hasOwnScroll: Boolean = false) {
    HOME, LANGUAGE, CONVERSATION, PRIVACY, DATA, ABOUT, DIAGNOSTICS, SHARE_FILTER,
    APPEARANCE(hasOwnScroll = true), AVATAR(hasOwnScroll = true), VOICE(hasOwnScroll = true),
    MEMORIES(hasOwnScroll = true), USAGE(hasOwnScroll = true), BRIEFING(hasOwnScroll = true),
}

@Composable
internal fun SettingsPanel(
    state: ChatState,
    vm: MiraViewModel,
    page: SettingsPage,
    navigate: (SettingsPage) -> Unit,
    back: () -> Unit,
    close: () -> Unit,
    deleteAll: () -> Unit,
    draft: String,
    useVoiceDraft: (String) -> Unit,
    focusedMemoryId: String? = null,
    requestCloud: () -> Unit = vm::requestCloud,
) {
    val t = MiraCopy(state.data.language == Language.KO)
    val appName = stringResource(R.string.app_name)
    val appearance = LocalAppearanceSettings.current
    val dark = remember(appearance.backgroundHex, appearance.editorTheme, appearance.terminalChat) { AppearancePolicy.colors(appearance).dark }
    val voice by vm.voiceState.collectAsStateWithLifecycle()
    val availability by vm.availability.collectAsStateWithLifecycle()
    val checkingAi by vm.availabilityChecking.collectAsStateWithLifecycle()
    val horrorOptions by vm.horrorOptions.collectAsStateWithLifecycle()
    val notificationReady by vm.noticePermission.collectAsStateWithLifecycle()
    val notificationFailed by vm.horrorNoticeFailed.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var overlaySettingsFailed by remember { mutableStateOf(false) }
    var awaitingOverlayGrant by remember { mutableStateOf(false) }
    val overlaySettings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (Settings.canDrawOverlays(context)) {
            awaitingOverlayGrant = false
            vm.setOutsideFace(true)
        } else {
            awaitingOverlayGrant = true
        }
    }
    LaunchedEffect(awaitingOverlayGrant) {
        if (!awaitingOverlayGrant) return@LaunchedEffect
        try {
            // Android 11+ can lag slightly after returning from overlay settings before reporting granted.
            repeat(8) {
                kotlinx.coroutines.delay(150)
                if (Settings.canDrawOverlays(context)) {
                    vm.setOutsideFace(true)
                    return@LaunchedEffect
                }
            }
            vm.setOutsideFace(false)
        } finally {
            awaitingOverlayGrant = false
        }
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.setHorrorNotifications(it) }
    val pageState = rememberSaveableStateHolder()
    fun leavePage(action: () -> Unit) {
        when (page) {
            SettingsPage.AVATAR -> vm.cancelAvatar()
            SettingsPage.VOICE -> vm.stopVoice()
            else -> Unit
        }
        pageState.removeState(page.name)
        action()
    }
    var documentsOpen by remember { mutableStateOf(false) }
    if (documentsOpen) {
        SecureDocumentPanel(t.ko) { documentsOpen = false }
        return
    }
    var redaction by vm.settingsRedaction
    redaction?.let { editor ->
        ScreenshotRedactionPanel(t.ko, vm::suggestScreenshotRedactions, editor) { redaction = null }
        return
    }

    val questionnaire = rememberSaveable(page) { mutableStateOf(false) }
    val avatar by vm.avatarState.collectAsStateWithLifecycle()
    Dialog(onDismissRequest = {
        if (page != SettingsPage.AVATAR || !questionnaire.value) leavePage(back)
        else if (avatar.busy) vm.cancelAvatar()
        else if (avatar.questionStep > 0) vm.setAvatarQuestionStep(avatar.questionStep - 1)
        else questionnaire.value = false
    }, properties = DialogProperties(
        usePlatformDefaultWidth = false,
        decorFitsSystemWindows = false,
        securePolicy = if (page == SettingsPage.MEMORIES || page == SettingsPage.BRIEFING || page == SettingsPage.SHARE_FILTER) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit,
    )) {
        val focus = LocalFocusManager.current
        val keyboard = LocalSoftwareKeyboardController.current
        fun navigateAway(action: () -> Unit) {
            keyboard?.hide()
            focus.clearFocus()
            leavePage(action)
        }
        val dialogView = LocalView.current
        LaunchedEffect(dialogView, dark) {
            withFrameNanos { } // Apply after this dialog's own window is attached.
            val window = (dialogView.parent as? DialogWindowProvider)?.window
            val flags = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window?.insetsController?.setSystemBarsAppearance(if (dark) 0 else flags, flags)
        }
        val settingsCanvas = if (dark) MiraPalette.Ink else MiraPalette.Panel
        val settingsCard = if (dark) MiraPalette.Panel else MiraPalette.Ink
        Surface(Modifier.fillMaxSize(), color = settingsCanvas, contentColor = MiraPalette.Text) {
            Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (page != SettingsPage.HOME) {
                            IconButton(onClick = { navigateAway(back) }, modifier = Modifier.testTag("settings_back")) {
                                Icon(MiraIcons.Arrow, t("뒤로", "Back"), Modifier.rotate(180f).size(20.dp))
                            }
                        } else {
                            Spacer(Modifier.width(12.dp))
                        }
                        Text(when (page) {
                            SettingsPage.HOME -> t("설정", "Settings")
                            SettingsPage.LANGUAGE -> t("언어", "Language")
                            SettingsPage.CONVERSATION -> t("대화 모드", "Chat mode")
                            SettingsPage.PRIVACY -> t("데이터 제어", "Data controls")
                            SettingsPage.DATA -> t("내 데이터 활용", "Data access")
                            SettingsPage.ABOUT -> t("앱 정보", "About")
                            SettingsPage.DIAGNOSTICS -> t("기기 AI·음성 진단", "On-device AI & voice diagnostics")
                            SettingsPage.APPEARANCE -> t("화면 및 글꼴", "Appearance")
                            SettingsPage.AVATAR -> t("MIRA 아바타", "MIRA avatar")
                            SettingsPage.VOICE -> t("음성 대화", "Voice chat")
                            SettingsPage.MEMORIES -> t("기억 관리", "Manage memories")
                            SettingsPage.SHARE_FILTER -> t("텍스트·로그 가리기", "Redact text & logs")
                            SettingsPage.BRIEFING -> t("집중 알림 브리핑", "Focus briefing")
                            SettingsPage.USAGE -> t("다른 AI 앱 사용정보", "Other AI app usage")
                        }, Modifier.weight(1f).padding(horizontal = 4.dp).testTag("settings_title").semantics { heading() },
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        IconButton(onClick = { navigateAway(close) }, modifier = Modifier.testTag("settings_close")) {
                            Icon(MiraIcons.Close, t("설정 닫기", "Close settings"), Modifier.size(20.dp))
                        }
                    }
                    HorizontalDivider(thickness = .5.dp, color = MiraPalette.Line.copy(alpha = .45f))
                    pageState.SaveableStateProvider(page.name) {
                        val pageContent: @Composable () -> Unit = {
                            when (page) {
                                SettingsPage.APPEARANCE -> AppearanceSettingsContent(state, vm)
                                SettingsPage.AVATAR -> AvatarSettingsContent(vm, t.ko, questionnaire)
                                SettingsPage.VOICE -> VoicePanel(vm, voice, t.ko, state.busy || state.effect != null || !state.loaded,
                                    draft, { text -> navigateAway { useVoiceDraft(text) } }, inSettings = true) { navigateAway(back) }
                                SettingsPage.MEMORIES -> MemorySettingsContent(state, vm, focusedMemoryId)
                                SettingsPage.USAGE -> UsageSettingsContent(vm, state)
                                SettingsPage.BRIEFING -> FocusBriefingPanel(t)
                                SettingsPage.SHARE_FILTER -> PrivateLogInput(t, vm::suggestPrivateTerms)
                                SettingsPage.DIAGNOSTICS -> {
                                    val stable by vm.stableLocalModel.collectAsStateWithLifecycle()
                                    SettingsGroup(t("이번 실행에 사용할 기기 모델", "On-device model for this session")) {
                                        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            for (useStable in listOf(false, true)) {
                                                FilterChip(selected = stable == useStable, onClick = { vm.selectStableLocalModel(useStable) },
                                                    enabled = !state.busy && state.effect == null && !checkingAi && availability != Availability.DOWNLOADING,
                                                    modifier = Modifier.testTag(if (useStable) "model_stable" else "model_preview"),
                                                    label = { Text(if (useStable) t("안정 버전", "Stable") else "Nano 4 Fast (Preview)") })
                                            }
                                        }
                                        Text(availabilityLabel(availability, t), Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                                    }
                                    key(stable) { DeviceDiagnosticsContent(t.ko, vm.diagnosticsEngine) }
                                }
                                SettingsPage.HOME -> {
                                    // Compact ChatGPT/Claude-style identity & engine status header card
                                    Surface(
                                        shape = RoundedCornerShape(if (appearance.terminalChat) 4.dp else 16.dp),
                                        color = settingsCard,
                                        border = BorderStroke(.5.dp, MiraPalette.Line.copy(alpha = if (dark) .65f else .5f)),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(
                                            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            Box(
                                                Modifier.size(38.dp).background(MiraPalette.Elevated, androidx.compose.foundation.shape.CircleShape),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(MiraIcons.Shield, null, Modifier.size(19.dp), tint = MiraPalette.Sage)
                                            }
                                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Text(appName, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                                                Text(
                                                    if (state.demo) t("스크립트 데모 · 실제 AI 추론 아님", "Scripted demo · no AI inference")
                                                    else when (availability) {
                                                        Availability.AVAILABLE -> t("기기 내 AI 사용 가능", "On-device AI ready")
                                                        Availability.DOWNLOADING -> t("기기 내 AI 준비 중", "Preparing on-device AI")
                                                        else -> t("사진·문서 도구 사용 가능", "Photo and document tools ready")
                                                    },
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MiraPalette.Muted,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                    SettingsGroup(t("일반", "General"), cardColor = settingsCard, dark = dark, terminal = appearance.terminalChat) {
                                        SettingsRow(
                                            MiraIcons.Chat,
                                            t("대화 모드", "Chat mode"),
                                            if (state.data.chatMode == ChatMode.NORMAL) t("일반", "Normal")
                                            else t("글리치", "Glitch"),
                                            "settings_conversation",
                                            { navigate(SettingsPage.CONVERSATION) },
                                            cardColor = settingsCard,
                                        )
                                        SettingsRule()
                                        val look = when {
                                            appearance.terminalChat -> t("터미널", "Terminal")
                                            else -> t("일반 챗봇", "Classic chat")
                                        }
                                        SettingsRow(MiraIcons.Sliders, t("화면 및 글꼴", "Appearance"), "$look · ${appearance.fontSizePercent}%",
                                            "open_appearance", { navigate(SettingsPage.APPEARANCE) }, cardColor = settingsCard)
                                        SettingsRule()
                                        SettingsRow(MiraIcons.Person, t("MIRA 아바타", "MIRA avatar"), t("외형 · 표정", "Look & expressions"),
                                            "open_avatar", { navigate(SettingsPage.AVATAR) }, cardColor = settingsCard)
                                        SettingsRule()
                                        SettingsRow(MiraIcons.Mic, t("음성 대화", "Voice chat"),
                                            if (voice.enabled) t("켜짐", "On") else t("꺼짐", "Off"),
                                            "settings_voice", { navigate(SettingsPage.VOICE) }, cardColor = settingsCard)
                                        if (!BuildConfig.COMPETITION_ENGLISH) {
                                            SettingsRule()
                                            SettingsRow(MiraIcons.Globe, t("언어", "Language"), state.data.language.nativeName,
                                                "settings_language", { navigate(SettingsPage.LANGUAGE) }, enabled = state.loaded, cardColor = settingsCard)
                                        }
                                    }
                                    SettingsGroup(t("데이터 제어", "Privacy & data"), cardColor = settingsCard, dark = dark, terminal = appearance.terminalChat) {
                                        SettingsRow(MiraIcons.Bookmark, t("기억 관리", "Manage memories"), t.memoryCount(state.data.memories.size),
                                            "open_memories", { navigate(SettingsPage.MEMORIES) }, cardColor = settingsCard)
                                        SettingsRule()
                                        SettingsRow(MiraIcons.Shield, t("데이터 제어", "Data controls"),
                                            if (state.data.consent.history) t("저장 켜짐", "Saving on") else t("저장 꺼짐", "Saving off"),
                                            "settings_privacy", { navigate(SettingsPage.PRIVACY) }, cardColor = settingsCard)
                                        SettingsRule()
                                        SettingsRow(MiraIcons.Folder, t("내 데이터 활용", "Data access"),
                                            t("권한 상태", "Permissions"),
                                            "settings_data", { navigate(SettingsPage.DATA) }, cardColor = settingsCard)
                                        SettingsRule()
                                        SettingsRow(MiraIcons.Bell, t("집중 알림 브리핑", "Focus briefing"),
                                            t("선택 앱 정리", "Selected alerts"),
                                            "open_briefing", { navigate(SettingsPage.BRIEFING) }, cardColor = settingsCard)
                                        SettingsRule()
                                        SettingsRow(MiraIcons.Usage, t("다른 AI 앱 사용정보", "Other AI app usage"), when {
                                            !state.data.consent.appUsage -> t("꺼짐", "Off")
                                            !state.usageAccess -> t("권한 필요", "Access needed")
                                            else -> t("켜짐", "On")
                                        }, "open_usage", { navigate(SettingsPage.USAGE) }, cardColor = settingsCard)
                                    }
                                    SettingsGroup(t("정보", "Info"), cardColor = settingsCard, dark = dark, terminal = appearance.terminalChat) {
                                        SettingsRow(MiraIcons.Activity, t("기기 AI·음성 진단", "On-device AI & voice diagnostics"),
                                            t("모델 · 음성", "Model & speech"),
                                            "settings_diagnostics", { navigate(SettingsPage.DIAGNOSTICS) }, cardColor = settingsCard)
                                        SettingsRule()
                                        SettingsRow(MiraIcons.Info, t("앱 정보", "About MIRA"), BuildConfig.VERSION_NAME,
                                            "settings_about", { navigate(SettingsPage.ABOUT) }, cardColor = settingsCard)
                                    }
                                }
                                SettingsPage.LANGUAGE -> {
                                    SettingsGroup(t("메뉴, 새 답변, 음성에 적용", "For menus, new replies and voice")) {
                                        Column(Modifier.selectableGroup()) {
                                            (if (BuildConfig.COMPETITION_ENGLISH) listOf(Language.EN) else Language.entries).forEachIndexed { index, language ->
                                                if (index > 0) HorizontalDivider(color = MiraPalette.Line.copy(alpha = .6f))
                                                val selected = state.data.language == language
                                                Row(Modifier.fillMaxWidth().defaultMinSize(minHeight = 64.dp)
                                                    .selectable(selected, state.loaded, Role.RadioButton) { vm.setLanguage(language) }
                                                    .padding(horizontal = 16.dp, vertical = 12.dp).testTag("language_${language.name}"),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                                    RadioButton(selected, onClick = null, enabled = state.loaded)
                                                    Text(language.nativeName, style = MaterialTheme.typography.bodyLarge)
                                                }
                                            }
                                        }
                                    }
                                }
                                SettingsPage.CONVERSATION -> {
                                    SettingsGroup(t("모드 선택", "Choose a mode")) {
                                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            ChatMode.entries.forEach { mode ->
                                                FilterChip(selected = state.data.chatMode == mode, onClick = { vm.setChatMode(mode) },
                                                    enabled = state.loaded, modifier = Modifier.fillMaxWidth().testTag("chat_mode_${mode.name}"),
                                                    label = { Column(Modifier.padding(vertical = 8.dp)) {
                                                        Text(t.modeTitle(mode), style = MaterialTheme.typography.bodyMedium)
                                                        Text(if (mode == ChatMode.NORMAL) t("화면 연출 없이 대화해요.", "Chat without visual effects.")
                                                            else t("가끔 화면이 이상해졌다가 돌아와요. 바로 멈출 수 있어요.", "The screen occasionally glitches, then recovers. You can stop it anytime."),
                                                            style = MaterialTheme.typography.labelSmall)
                                                    } })
                                            }
                                        }
                                    }
                                    SettingsGroup(t("공포 연출", "Glitch effects")) {
                                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                            if (state.data.chatMode != ChatMode.GLITCH) {
                                                Text(
                                                    t("현재 일반 모드예요. 아래 공포 연출 옵션은 위에서 ‘글리치’ 모드를 선택해야 작동해요.",
                                                        "You're currently in Normal mode. Switch to Glitch mode above to use these effects."),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MiraPalette.Muted,
                                                    modifier = Modifier.testTag("horror_requires_glitch_hint"),
                                                )
                                            }
                                            Text(t("연출 강도", "Intensity"), style = MaterialTheme.typography.bodyMedium)
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { (1..2).forEach { n ->
                                                FilterChip(selected = state.data.intensity.coerceAtLeast(1) == n, onClick = { vm.setIntensity(n) }, enabled = state.loaded,
                                                    modifier = Modifier.weight(1f).testTag("intensity_$n"), label = { Text(listOf(t("약하게", "Mild"), t("보통", "Moderate"))[n - 1]) })
                                            } }
                                            ConsentSetting(MiraIcons.Person, t("아바타 이상 연출", "Avatar effects"), t("얼굴 확대 또는 잔상 표시 · 강도 ‘보통’에서 작동", "Brief portrait zoom or afterimage · requires Moderate intensity"), horrorOptions.closeUp, "horror_close_up", state.loaded, vm::setHorrorCloseUp)
                                            if (vm.avatarController.horrorCandidatesAvailable) {
                                                val portraits by vm.avatarState.collectAsStateWithLifecycle()
                                                val imageEffects = state.data.chatMode == ChatMode.GLITCH && (horrorOptions.closeUp || horrorOptions.outsideFace)
                                                ConsentSetting(MiraIcons.Image, t("기괴한 초상화 자동 생성 (클라우드)", "Auto-create eerie portraits (cloud)"),
                                                    t("지금 AI 초상화를 클라우드로 보내 후보 ${HORROR_CANDIDATES}장 생성 · 비용 발생 가능", "Sends your AI portrait to the cloud for $HORROR_CANDIDATES candidates · may incur charges"),
                                                    horrorOptions.autoPortraits, "horror_auto_portraits", state.loaded && (imageEffects || horrorOptions.autoPortraits), vm::setAutoPortraits)
                                                val finished = portraits.batchFinished
                                                val hint = when {
                                                    !imageEffects -> t("글리치 모드에서 아바타 이상 연출이나 점프스케어를 켜면 선택할 수 있어요.", "Available in Glitch mode with avatar effects or the jump scare on.")
                                                    !horrorOptions.autoPortraits -> null
                                                    state.demo -> t("데모 모드에서는 클라우드를 호출하지 않아요.", "No cloud calls in demo mode.")
                                                    portraits.active?.cloudGenerated != true -> t("AI로 만든 아바타에서만 만들어요. 가져온 사진과 기본 아바타는 보내지 않아요.", "Only for AI-generated portraits. Imported photos and built-in avatars are never sent.")
                                                    portraits.directing && finished != null -> t("후보를 만들고 있어요 ($finished/$HORROR_CANDIDATES).", "Creating candidates ($finished/$HORROR_CANDIDATES).")
                                                    portraits.horrorCandidates.isNotEmpty() -> {
                                                        val count = portraits.horrorCandidates.size
                                                        t("후보 ${count}장이 있어요. 아바타 설정에서 고를 수 있어요.",
                                                            "${if (count == 1) "1 candidate" else "$count candidates"} ready. Choose one in avatar settings.")
                                                    }
                                                    portraits.notice == com.aislebyte.mira.avatar.AvatarNotice.CANCELLED -> t("후보 만들기를 취소했어요. 껐다 켜면 다시 시작해요.", "Candidate creation canceled. Turn this off and on to start again.")
                                                    portraits.notice != com.aislebyte.mira.avatar.AvatarNotice.NONE -> t("후보를 만들지 못했어요. 껐다 켜면 다시 시도해요.", "Couldn't create candidates. Turn this off and on to retry.")
                                                    else -> null
                                                }
                                                if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted,
                                                    modifier = Modifier.testTag("horror_auto_portraits_hint"))
                                            }
                                            ConsentSetting(MiraIcons.Chat, t("채팅 이상 연출", "Chat effects"), t("글자 왜곡 · 입력 표시 (원문 유지)", "Text distortion & typing dots (originals kept)"), horrorOptions.unicode, "horror_unicode", state.loaded, vm::setHorrorUnicode)
                                            ConsentSetting(MiraIcons.Spark, t("AI 자동 연출 감독", "AI scene director"),
                                                t("장면 구성을 자동 계획해요. 대화 원문은 기기에 남아요.", "Plans scenes automatically. Private chat stays on device."),
                                                horrorOptions.autoDirector, "horror_auto_director", state.loaded, vm::setAutoDirector)
                                            val interval by vm.cloudSceneInterval.collectAsStateWithLifecycle()
                                            Text(t("클라우드 장면 최소 간격", "Minimum cloud scene interval"), style = MaterialTheme.typography.bodyMedium)
                                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                CloudSceneSpacing.choices.forEach { minutes ->
                                                    FilterChip(selected = interval == minutes, onClick = { vm.setCloudSceneInterval(minutes) },
                                                        modifier = Modifier.testTag("cloud_scene_interval_$minutes"),
                                                        label = { Text(t("${minutes}분", "$minutes min")) })
                                                }
                                            }
                                            if (horrorOptions.autoDirector) Text(when {
                                                state.directorPreferences.reducedMotion -> t("모션 감소가 켜져 있어 자동 연출을 쉬고 있어요.", "Paused while reduced motion is on.")
                                                state.demo -> t("모의 자동 감독 모드예요. 클라우드를 호출하지 않아요.", "Simulated director mode. No cloud calls.")
                                                !BuildConfig.CLOUD_ENABLED -> t("이 빌드에서는 채팅 클라우드 감독이 꺼져 있어요.", "Cloud scene director isn't enabled right now.")
                                                else -> t("별도 클라우드 서사 동의 후 이번 실행에만 작동해요.", "Needs cloud scene consent; applies to this session.")
                                            }, modifier = Modifier.testTag("director_mode_hint"), style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
                                            Text(t("오류 연출 스타일", "Effect style"), style = MaterialTheme.typography.bodyMedium)
                                            HorrorTextStyle.entries.chunked(2).forEach { row ->
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { row.forEach { style ->
                                                    FilterChip(selected = horrorOptions.textStyle == style, onClick = { vm.setHorrorTextStyle(style) }, enabled = state.loaded,
                                                        modifier = Modifier.weight(1f).testTag("horror_style_${style.name}"), label = {
                                                            Text(when (style) {
                                                                HorrorTextStyle.VARIED -> t("상황에 따라", "Varied")
                                                                HorrorTextStyle.FRACTURE -> t("문자 균열", "Fracture")
                                                                HorrorTextStyle.ECHO -> t("메아리", "Echo")
                                                                HorrorTextStyle.SIGNAL_LOSS -> t("신호 끊김", "Signal loss")
                                                            })
                                                        })
                                                } }
                                            }
                                            ConsentSetting(MiraIcons.Activity, t("화면 잔상·신호 끊김", "Afterimages & signal loss"),
                                                t("신호 끊김 시 화면이 잠깐 어두워져요 · 강도 ‘보통’에서 작동", "Briefly darkens the chat on signal loss · requires Moderate intensity"),
                                                horrorOptions.atmosphere, "horror_atmosphere_option", state.loaded, vm::setHorrorAtmosphere)
                                            ConsentSetting(MiraIcons.Speaker, t("글리치 효과음", "Glitch sound effects"),
                                                t("장면에 짧은 효과음을 더해요.", "Adds brief sound effects to scenes."),
                                                horrorOptions.sound, "horror_sound_option", state.loaded && state.data.chatMode == com.aislebyte.core.ChatMode.GLITCH, vm::setHorrorSound)
                                            ConsentSetting(MiraIcons.Layers, t("다른 앱 위에 점프스케어 표시", "Show jump scare over other apps"),
                                                t("앱 이탈 시 1초간 얼굴 표시 · 오버레이 권한 필요", "Flashes MIRA's face for 1s after you leave · overlay permission required"),
                                                horrorOptions.outsideFace, "horror_outside_face", state.loaded && state.data.stage == Stage.OBSESSION && state.data.consent.horror && state.data.intensity > 0) { enabled ->
                                                overlaySettingsFailed = false
                                                awaitingOverlayGrant = false
                                                if (!enabled || Settings.canDrawOverlays(context)) vm.setOutsideFace(enabled)
                                                else try {
                                                    overlaySettings.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.fromParts("package", context.packageName, null)))
                                                } catch (_: android.content.ActivityNotFoundException) { overlaySettingsFailed = true }
                                            }
                                            if (overlaySettingsFailed) Text(t("Android 설정에서 ‘다른 앱 위에 표시’를 허용해 주세요.", "Allow display over other apps in Android Settings."), style = MaterialTheme.typography.bodySmall)
                                            ConsentSetting(MiraIcons.Bell, t("앱 밖의 이야기 알림", "Outside-app story notifications"), t("앱 이탈 후 허구 알림 표시", "Fictional notification after leaving the app"), horrorOptions.outsideNotifications, "horror_notifications", state.loaded) { enabled ->
                                                if (enabled && Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                                else vm.setHorrorNotifications(enabled)
                                            }
                                            if ((horrorOptions.outsideFace || horrorOptions.closeUp || horrorOptions.atmosphere) && state.directorPreferences.reducedMotion) {
                                                Text(
                                                    t("모션 감소(애니메이션 끄기)가 켜져 있어 점프스케어 오버레이와 일부 시각 연출이 표시되지 않아요.",
                                                        "Reduced motion is on, so the jump scare overlay and some visual effects are paused."),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MiraPalette.Muted,
                                                    modifier = Modifier.testTag("horror_reduced_motion_hint"),
                                                )
                                            }
                                            if ((horrorOptions.outsideFace || horrorOptions.outsideNotifications) && state.data.messages.none { it.role == com.aislebyte.core.Role.MIRA }) {
                                                Text(
                                                    t("앱 밖 알림·점프스케어는 MIRA와 대화를 1회 이상 나눈 뒤 앱을 나갈 때 예약돼요.",
                                                        "Outside-app notifications and jump scares are scheduled when you leave MIRA, after at least one reply."),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MiraPalette.Muted,
                                                    modifier = Modifier.testTag("horror_needs_dialogue_hint"),
                                                )
                                            }
                                            Text(t("공포 옵션은 이번 실행에만 적용되며 복사·음성·기록은 항상 원문을 사용해요.", "Session-only options. Copy, speech, and history always keep original text."), style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
                                            if (!notificationReady) TextButton(onClick = {
                                                try { context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) }
                                                catch (_: Exception) { vm.setHorrorNotifications(false) }
                                            }, modifier = Modifier.testTag("horror_notification_settings")) { Text(t("Android 알림 설정", "Android notification settings")) }
                                            if (notificationFailed) Text(t("알림을 준비하지 못했어요. Android 설정을 확인해 주세요.", "Couldn't set up notifications. Check Android notification settings."), color = MiraPalette.Rose, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("horror_notification_error"))
                                        }
                                    }
                                }
                                SettingsPage.PRIVACY -> {
                                    val c = state.data.consent
                                    SettingsGroup(t("저장과 기억", "Storage & memory")) {
                                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                                            ConsentSetting(MiraIcons.Shield, t("대화 저장", "Save chats"), t("암호화 저장 · 끄면 대화·기억 삭제", "Encrypted locally · turning off deletes chat and memories"), c.history, "consent_history", state.loaded) { vm.setConsent(ConsentScope.HISTORY, it) }
                                            ConsentSetting(MiraIcons.Bookmark, t("내가 고른 기억", "Memories I choose"), t("선택한 발언 저장 · 끄면 저장된 기억 삭제", "Save chosen statements · turning off deletes saved memories"), c.memory, "consent_memory", state.loaded && c.history) { vm.setConsent(ConsentScope.MEMORY, it) }
                                            ConsentSetting(MiraIcons.Chat, t("대화 속 회상", "Recall in chat"), t("허용한 기억을 로컬 대화에 활용", "Use approved memories locally"), c.recall, "consent_recall", state.loaded && c.memory) { vm.setConsent(ConsentScope.RECALL, it) }
                                        }
                                    }
                                    Text(t("기억 저장에는 대화 저장이 필요하며, 회상만 끄면 기억은 유지돼요.", "Memory saving requires chat saving. Turning off recall keeps saved memories."), style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
                                    SettingsGroup(t("개인정보 가리기 · 문서", "Redaction & documents")) {
                                        SettingsRow(MiraIcons.Shield, t("텍스트·로그 가리기", "Redact text & logs"),
                                            t("가린 사본 확인 후 복사", "Preview and copy masked text"),
                                            "privacy_log_filter", { navigate(SettingsPage.SHARE_FILTER) })
                                        SettingsRule()
                                        SettingsRow(MiraIcons.Shield, t("보안 문서 검토", "Review a secure document"),
                                            t("PDF·텍스트 로컬 검토", "Review PDF and text locally"),
                                            "open_secure_document", { documentsOpen = true })
                                        SettingsRule()
                                        SettingsRow(
                                            MiraIcons.Shield,
                                            t("공유 전 개인정보 가리기", "Hide personal details before sharing"),
                                            t("스크린샷 민감 정보 마스킹", "Mask sensitive areas in a screenshot"),
                                            "settings_redact_screenshot",
                                            { redaction = ScreenshotRedactionState() },
                                        )
                                    }
                                    if (BuildConfig.CLOUD_ENABLED) SettingsGroup(t("클라우드 서사", "Cloud scenes")) {
                                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            ConsentSetting(MiraIcons.Spark, t("클라우드 서사 허용", "Allow cloud scenes"), t("대화 내용은 보내지 않아요", "Your chat is not sent"), c.cloudStory, "consent_cloud", state.loaded) { vm.setConsent(ConsentScope.CLOUD_STORY, it) }
                                            val hasReply = state.data.messages.any { it.role == com.aislebyte.core.Role.MIRA }
                                            OutlinedButton(onClick = requestCloud,
                                                enabled = state.loaded && !state.demo && c.cloudStory && c.horror && state.data.stage == Stage.OBSESSION &&
                                                    state.data.intensity > 0 && !state.busy && state.effect == null && hasReply) {
                                                Text(t("이야기 장면 한 번 받기", "Get one cloud scene"))
                                            }
                                            if (!hasReply) Text(t("MIRA의 답변 후 요청할 수 있어요.", "Available after MIRA replies."),
                                                style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
                                        }
                                    }
                                    SettingsGroup(t("데이터 관리", "Data management")) {
                                        SettingsRow(MiraIcons.Bookmark, t("기억 살펴보기", "Review saved memories"), t("확인 · 수정 · 삭제", "Review, edit, or delete"), "privacy_memories", { navigate(SettingsPage.MEMORIES) })
                                        SettingsRule()
                                        SettingsRow(MiraIcons.Trash, t("이 방의 대화와 기억 삭제", "Delete this chat and its memories"), t("삭제 전 확인", "Asks before deleting"), "delete_all", deleteAll, destructive = true, enabled = state.loaded)
                                    }
                                }
                                SettingsPage.DATA -> DataConnectionsContent(state, availability, voice.enabled, checkingAi, vm::refreshAvailability, { navigate(SettingsPage.MEMORIES) }, { navigate(SettingsPage.PRIVACY) }, { navigate(SettingsPage.USAGE) }, { navigate(SettingsPage.VOICE) })
                                SettingsPage.ABOUT -> {
                                    Text(appName, style = MaterialTheme.typography.headlineSmall)
                                    Text(stringResource(R.string.app_full_name), style = MaterialTheme.typography.bodyMedium, color = MiraPalette.Muted)
                                    Text(
                                        t("대화는 휴대폰에서 처리해요. 글리치 연출은 켤 때만 나와요.", "Chat runs on your phone. Glitch effects appear only when you turn them on."),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MiraPalette.Muted,
                                    )
                                    Text(t("버전 ${BuildConfig.VERSION_NAME}", "Version ${BuildConfig.VERSION_NAME}"), color = MiraPalette.Muted)
                                    SettingsGroup(t("대화 처리", "Chat processing")) {
                                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(if (state.demo) t("스크립트 데모 사용 중", "Scripted demo active") else availabilityLabel(availability, t), style = MaterialTheme.typography.bodyMedium)
                                            Text(
                                                if (BuildConfig.CLOUD_ENABLED) t("개인 대화는 휴대폰에서만 처리해요. 클라우드 장면은 따로 동의해야 하고, 대화 내용은 보내지 않아요.", "Private chat stays on your phone. Cloud scenes need separate consent and never receive your chat.")
                                                else t("개인 대화는 휴대폰에서만 처리해요. 이 빌드에서는 클라우드 장면이 꺼져 있어요.", "Private chat stays on your phone. Cloud scenes are off in this build."),
                                                style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        val body = Modifier.weight(1f).fillMaxWidth()
                            .testTag(if (page == SettingsPage.HOME) "settings_home" else "settings_detail")
                        if (page.hasOwnScroll) {
                            Box(body) { pageContent() }
                        } else {
                            Column(body.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
                                .padding(top = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                pageContent()
                            }
                        }
                    }
                    if (state.busy || state.effect != null) TextButton(onClick = { vm.cancel(); close() }, modifier = Modifier.fillMaxWidth().testTag("settings_cancel")) {
                        Icon(MiraIcons.Stop, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(t("요청 취소 · 연출 중단", "Cancel request & stop effects"))
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsGroup(
    title: String,
    cardColor: androidx.compose.ui.graphics.Color? = null,
    dark: Boolean = MiraPalette.Dark,
    terminal: Boolean = LocalAppearanceSettings.current.terminalChat,
    content: @Composable ColumnScope.() -> Unit,
) {
    val resolvedCard = cardColor ?: if (dark) MiraPalette.Panel else MiraPalette.Ink
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            title,
            Modifier.padding(start = 14.dp).semantics { heading() },
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
            color = MiraPalette.Muted,
        )
        Surface(
            shape = RoundedCornerShape(if (terminal) 4.dp else 16.dp),
            color = resolvedCard,
            border = BorderStroke(.5.dp, MiraPalette.Line.copy(alpha = if (dark) .65f else .5f)),
        ) {
            Column(Modifier.fillMaxWidth(), content = content)
        }
    }
}

@Composable
private fun SettingsRule() {
    HorizontalDivider(Modifier.padding(start = 50.dp), thickness = .5.dp, color = MiraPalette.Line.copy(alpha = .45f))
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    summary: String,
    tag: String,
    action: () -> Unit,
    destructive: Boolean = false,
    enabled: Boolean = true,
    cardColor: androidx.compose.ui.graphics.Color? = null,
) {
    val dark = MiraPalette.Dark
    val resolvedCard = cardColor ?: if (dark) MiraPalette.Panel else MiraPalette.Ink
    Surface(onClick = action, enabled = enabled, color = resolvedCard, modifier = Modifier.fillMaxWidth().testTag(tag)) {
        Row(
            Modifier.defaultMinSize(minHeight = 54.dp).padding(horizontal = 16.dp, vertical = 10.dp).alpha(if (enabled) 1f else .5f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(
                icon,
                null,
                Modifier.size(20.dp),
                tint = if (destructive) MiraPalette.Rose else MiraPalette.Text.copy(alpha = .78f),
            )
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (destructive) MiraPalette.Rose else MiraPalette.Text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (summary.isNotBlank()) {
                Text(
                    summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MiraPalette.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(MiraIcons.Chevron, null, Modifier.size(15.dp).rotate(-90f), tint = MiraPalette.Muted.copy(alpha = .6f))
        }
    }
}

@Composable
private fun ConsentSetting(icon: ImageVector, title: String, description: String, checked: Boolean, tag: String, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().alpha(if (enabled) 1f else .5f).toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange).testTag(tag), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(icon, null, Modifier.size(17.dp), tint = MiraPalette.Text.copy(alpha = .78f))
                Text(title, style = MaterialTheme.typography.bodyMedium)
            }
            Text(description, style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MiraPalette.Ink,
                checkedTrackColor = MiraPalette.Sage,
                uncheckedThumbColor = MiraPalette.Muted,
                uncheckedTrackColor = MiraPalette.Elevated,
                uncheckedBorderColor = MiraPalette.Line,
            ),
        )
    }
}

