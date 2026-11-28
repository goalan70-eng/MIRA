package com.aislebyte.mira.ui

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
import com.aislebyte.mira.appearance.AppearanceStyle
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
) {
    val t = MiraCopy(state.data.language == Language.KO)
    val appName = stringResource(R.string.app_name)
    val appearance = LocalAppearanceSettings.current
    val dark = remember(appearance.backgroundHex, appearance.editorTheme) { AppearancePolicy.colors(appearance).dark }
    val voice by vm.voiceState.collectAsStateWithLifecycle()
    val availability by vm.availability.collectAsStateWithLifecycle()
    val checkingAi by vm.availabilityChecking.collectAsStateWithLifecycle()
    val horrorOptions by vm.horrorOptions.collectAsStateWithLifecycle()
    val notificationReady by vm.noticePermission.collectAsStateWithLifecycle()
    val notificationFailed by vm.horrorNoticeFailed.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var overlaySettingsFailed by remember { mutableStateOf(false) }
    val overlaySettings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        vm.setOutsideFace(Settings.canDrawOverlays(context))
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

    Dialog(onDismissRequest = { leavePage(back) }, properties = DialogProperties(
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
        Surface(Modifier.fillMaxSize(), color = MiraPalette.Ink, contentColor = MiraPalette.Text) {
            Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (page != SettingsPage.HOME) {
                            IconButton(onClick = { navigateAway(back) }, modifier = Modifier.testTag("settings_back")) {
                                Icon(MiraIcons.Arrow, t("뒤로", "Back"), Modifier.rotate(180f))
                            }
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
                        }, Modifier.weight(1f).padding(horizontal = 8.dp).testTag("settings_title").semantics { heading() },
                            style = MaterialTheme.typography.titleLarge)
                        IconButton(onClick = { navigateAway(close) }, modifier = Modifier.testTag("settings_close")) { Icon(MiraIcons.Close, t("설정 닫기", "Close settings")) }
                    }
                    HorizontalDivider(color = MiraPalette.Line.copy(alpha = .5f))
                    pageState.SaveableStateProvider(page.name) {
                        val pageContent: @Composable () -> Unit = {
                            when (page) {
                                SettingsPage.APPEARANCE -> AppearanceSettingsContent(state, vm)
                                SettingsPage.AVATAR -> AvatarSettingsContent(vm, t.ko)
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
                                    SettingsGroup(t("일반", "General")) {
                                        if (!BuildConfig.COMPETITION_ENGLISH) {
                                            SettingsRow(MiraIcons.Globe, t("언어", "Language"), state.data.language.nativeName,
                                                "settings_language", { navigate(SettingsPage.LANGUAGE) }, enabled = state.loaded)
                                            SettingsRule()
                                        }
                                        val look = when (AppearanceStyle.entries.firstOrNull { it.matches(appearance) }) {
                                            AppearanceStyle.CLASSIC -> t("클래식", "Classic")
                                            AppearanceStyle.PAPER -> t("페이퍼", "Paper")
                                            AppearanceStyle.SAGE -> t("세이지", "Sage")
                                            AppearanceStyle.NIGHT -> t("나이트", "Night")
                                            null -> t("직접 설정", "Custom")
                                        }
                                        SettingsRow(MiraIcons.Sliders, t("화면 및 글꼴", "Appearance"), "$look · ${appearance.fontSizePercent}%",
                                            "open_appearance", { navigate(SettingsPage.APPEARANCE) })
                                        SettingsRule()
                                        SettingsRow(MiraIcons.Mic, t("음성 대화", "Voice chat"),
                                            if (voice.enabled) t("이번 실행에서 켜짐", "On for this session") else t("꺼짐", "Off"),
                                            "settings_voice", { navigate(SettingsPage.VOICE) })
                                    }
                                    SettingsGroup(t("개인화", "Personalization")) {
                                        SettingsRow(MiraIcons.Person, t("MIRA 아바타", "MIRA avatar"), t("사진·외형·표정", "Photo, appearance and expressions"),
                                            "open_avatar", { navigate(SettingsPage.AVATAR) })
                                        SettingsRule()
                                        SettingsRow(MiraIcons.Chat, t("대화 모드", "Chat mode"), t.modeTitle(state.data.chatMode),
                                            "settings_conversation", { navigate(SettingsPage.CONVERSATION) })
                                        SettingsRule()
                                        SettingsRow(MiraIcons.Bookmark, t("기억 관리", "Manage memories"), t.memoryCount(state.data.memories.size),
                                            "open_memories", { navigate(SettingsPage.MEMORIES) })
                                    }
                                    SettingsGroup(t("개인정보 및 데이터", "Privacy & data")) {
                                        SettingsRow(MiraIcons.Shield, t("데이터 제어", "Data controls"),
                                            if (state.data.consent.history) t("대화 저장 켜짐", "Chat saving on") else t("대화 저장 꺼짐", "Chat saving off"),
                                            "settings_privacy", { navigate(SettingsPage.PRIVACY) })
                                        SettingsRule()
                                        SettingsRow(MiraIcons.Folder, t("내 데이터 활용", "Data access"),
                                            t("기억·마이크·사용정보 권한", "Memory, microphone and usage access"),
                                            "settings_data", { navigate(SettingsPage.DATA) })
                                        SettingsRule()
                                        SettingsRow(MiraIcons.Bell, t("집중 알림 브리핑", "Focus briefing"),
                                            t("선택한 앱의 알림 정리", "Review alerts from selected apps"),
                                            "open_briefing", { navigate(SettingsPage.BRIEFING) })
                                        SettingsRule()
                                        SettingsRow(MiraIcons.Usage, t("다른 AI 앱 사용정보", "Other AI app usage"), when {
                                            !state.data.consent.appUsage -> t("사용 안 함", "Off")
                                            !state.usageAccess -> t("Android 접근 허용 필요", "Android access required")
                                            else -> t("사용량 기반 연출 켜짐", "Usage-based effects on")
                                        }, "open_usage", { navigate(SettingsPage.USAGE) })
                                    }
                                    SettingsGroup(t("지원", "Support")) {
                                        SettingsRow(MiraIcons.Activity, t("기기 AI·음성 진단", "On-device AI & voice diagnostics"),
                                            t("한국어·영어 모델과 오프라인 음성 확인", "Check Korean and English model and offline voice support"),
                                            "settings_diagnostics", { navigate(SettingsPage.DIAGNOSTICS) })
                                        SettingsRule()
                                        SettingsRow(MiraIcons.Info, t("앱 정보", "About"), "$appName · ${BuildConfig.VERSION_NAME}",
                                            "settings_about", { navigate(SettingsPage.ABOUT) })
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
                                                        Text(if (mode == ChatMode.NORMAL) t("화면 연출 없이 MIRA와 대화해요.", "Chat with MIRA without visual effects.")
                                                            else t("선택하면 채팅 화면이 가끔 어긋났다 돌아와요. MIRA의 말투는 같아요.", "Allow occasional visual glitches in chat. MIRA speaks as usual."),
                                                            style = MaterialTheme.typography.labelSmall)
                                                    } })
                                            }
                                        }
                                    }
                                    SettingsGroup(t("공포 연출", "Horror effects")) {
                                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                            Text(t("클라우드 감독을 켜면 Gemini가 공포 장면을 설계하고 Nano가 기기에서 재생·보류·건너뛰기를 결정해요. 개인 대화와 기억, 사진, 문서는 감독에게 보내지 않아요.",
                                                "With the cloud director enabled, Gemini designs horror scenes and Nano decides on device whether to play, hold or skip. Private chats, memories, photos and documents stay on this device."), style = MaterialTheme.typography.bodySmall)
                                            Text(t("연출 강도", "Intensity"), style = MaterialTheme.typography.bodyMedium)
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { (1..2).forEach { n ->
                                                FilterChip(selected = state.data.intensity.coerceAtLeast(1) == n, onClick = { vm.setIntensity(n) }, enabled = state.loaded,
                                                    modifier = Modifier.weight(1f).testTag("intensity_$n"), label = { Text(listOf(t("약하게", "Mild"), t("보통", "Moderate"))[n - 1]) })
                                            } }
                                            ConsentSetting(MiraIcons.Person, t("아바타 이상 연출", "Avatar anomalies"), t("글리치 모드의 보통 강도에서 MIRA의 얼굴이 잠깐 확대되거나 옆에 잔상이 남아요.", "In Glitch mode at Moderate intensity, her portrait may briefly zoom in or leave an afterimage"), horrorOptions.closeUp, "horror_close_up", state.loaded, vm::setHorrorCloseUp)
                                            ConsentSetting(MiraIcons.Chat, t("채팅 이상 연출", "Chat anomalies"), t("글자가 흐트러지거나 사라지고, 내 쪽에 입력 표시가 잠깐 나타날 수 있어요. 원문과 초안은 보존돼요.", "Words may distort or disappear, or typing dots may appear on your side. Your messages and drafts stay intact."), horrorOptions.unicode, "horror_unicode", state.loaded, vm::setHorrorUnicode)
                                            ConsentSetting(MiraIcons.Spark, t("AI 자동 연출 감독", "AI scene director"),
                                                t("클라우드 감독이 화면 연출을 설계하고, 기기의 Gemini Nano가 MIRA의 답변 뒤에 재생할지, 다음 기회로 미룰지 판단해요. 대화 원문은 기기에 남고, 클라우드 연출에는 별도 동의가 필요해요. 앱 사용량 기반 연출은 기기에서 만들어요.", "The cloud director designs a visual scene. On-device Gemini Nano decides whether to play it after MIRA’s reply, save it for later, or skip it. Chat stays on this device. Cloud scenes require separate consent. App usage scenes are planned locally."),
                                                horrorOptions.autoDirector, "horror_auto_director", state.loaded, vm::setAutoDirector)
                                            val interval by vm.cloudSceneInterval.collectAsStateWithLifecycle()
                                            Text(t("클라우드 장면 최소 간격", "Minimum time between cloud scenes"), style = MaterialTheme.typography.bodyMedium)
                                            Text(t("마지막 장면이 시작된 때부터 모든 대화방에 적용돼요. 기다리는 동안에도 대화는 계속할 수 있어요.",
                                                "Measured from the start of the last cloud scene, across all chats. You can keep chatting while you wait."),
                                                style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
                                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                CloudSceneSpacing.choices.forEach { minutes ->
                                                    FilterChip(selected = interval == minutes, onClick = { vm.setCloudSceneInterval(minutes) },
                                                        modifier = Modifier.testTag("cloud_scene_interval_$minutes"),
                                                        label = { Text(t("${minutes}분", "$minutes min")) })
                                                }
                                            }
                                            if (horrorOptions.autoDirector) Text(when {
                                                state.directorPreferences.reducedMotion -> t("모션 감소가 켜져 있어 자동 장면 설계와 재생을 쉬고 있어요.", "Reduced motion is enabled; automatic scene planning and playback are paused.")
                                                state.demo -> t("현재는 모의 자동 감독이에요. 실제 클라우드 AI를 호출하지 않아요.", "The current director is an authored mock. No cloud AI is called.")
                                                !BuildConfig.CLOUD_ENABLED -> t("사용량 기반 장면은 기기에서 설계해요. 이 빌드에서는 채팅의 클라우드 감독이 꺼져 있어요.", "Usage-based scenes are planned on this device. The cloud director for chat is disabled in this build.")
                                                else -> t("별도 클라우드 서사 동의 후 작동해요. 최근 연출 정보는 이번 실행에만 유지하고 감독을 끄면 지워요.", "Requires separate cloud-story consent. Recent scene metadata stays only for this session and is cleared when the director is disabled.")
                                            }, modifier = Modifier.testTag("director_mode_hint"), style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
                                            Text(t("오류 연출 스타일", "Anomaly style"), style = MaterialTheme.typography.bodyMedium)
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
                                            Text(if (horrorOptions.autoDirector) t("상황에 따라 선택하면 감독이 허용된 스타일을 골라요. 직접 고른 스타일과 효과 허용은 감독도 지켜요. 복사·음성·기록은 원문을 사용해요.", "Varied lets the director choose an allowed style. Your manual style and effect permissions remain authoritative. Copy, speech and history use original text.")
                                                else t("상황에 따라 선택하면 사건마다 세 스타일을 번갈아 보여줘요. 복사·음성·대화 기록에는 원문을 사용해요.", "Varied cycles through three styles across events. Copy, speech and history use the original text."), style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
                                            ConsentSetting(MiraIcons.Activity, t("화면 잔상·신호 끊김", "Afterimages & signal loss"),
                                                t("보통 강도의 신호 끊김 장면에서는 채팅 화면이 한 번 잠깐 어두워져요. 모션 감소를 켜면 화면 효과를 생략해요.", "At Moderate intensity, Signal loss briefly darkens the chat once. Reduced motion skips screen effects."),
                                                horrorOptions.atmosphere, "horror_atmosphere_option", state.loaded, vm::setHorrorAtmosphere)
                                            ConsentSetting(MiraIcons.Speaker, t("글리치 효과음", "Glitch sound effects"),
                                                t("채팅 장면에 작은 잡음이나 긁히는 소리를 더해요.", "Play soft static or scratching sounds during chat scenes."),
                                                horrorOptions.sound, "horror_sound_option", state.loaded && state.data.chatMode == com.aislebyte.core.ChatMode.GLITCH, vm::setHorrorSound)
                                            ConsentSetting(MiraIcons.Layers, t("다른 앱 위에 점프스케어 표시", "Show jump scare over other apps"),
                                                t("글리치 모드에서 대화 후 앱을 나가면 MIRA의 얼굴이 갑자기 화면 대부분을 1초간 덮어요. Android에서 ‘다른 앱 위에 표시’를 허용해야 해요.",
                                                    "After you leave a Glitch mode chat, MIRA’s face suddenly fills most of the screen for one second. Requires Android’s display-over-other-apps access."),
                                                horrorOptions.outsideFace, "horror_outside_face", state.loaded && state.data.stage == Stage.OBSESSION && state.data.consent.horror && state.data.intensity > 0) { enabled ->
                                                overlaySettingsFailed = false
                                                if (!enabled || Settings.canDrawOverlays(context)) vm.setOutsideFace(enabled)
                                                else try {
                                                    overlaySettings.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.fromParts("package", context.packageName, null)))
                                                } catch (_: android.content.ActivityNotFoundException) { overlaySettingsFailed = true }
                                            }
                                            if (overlaySettingsFailed) Text(t("Android 설정에서 MIRA의 ‘다른 앱 위에 표시’를 허용해 주세요.", "Allow display over other apps for MIRA in Android settings."))
                                            ConsentSetting(MiraIcons.Bell, t("앱 밖의 이야기 알림", "Outside-app story notices"), t("글리치 모드에서 대화 후 앱을 나가면 상황에 맞는 허구의 알림", "A fictional contextual notice after leaving a conversation in Glitch mode"), horrorOptions.outsideNotifications, "horror_notifications", state.loaded) { enabled ->
                                                if (enabled && Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                                else vm.setHorrorNotifications(enabled)
                                            }
                                            Text(t("이 공포 설정은 이번 실행에만 적용돼요. 확대·화면 잔상·알림은 기본적으로 꺼져 있어요. 알림은 어떤 앱을 여는지 조회하지 않으며, 표시 시점·소리·배너는 Android 설정에 따라 달라요. 앱으로 돌아오거나 나가기 버튼을 누르면 예약을 취소해요.", "These horror options apply to this session. Close-ups, screen artifacts and notices default off. Notices do not inspect which app you open; timing, sound and banners depend on Android. Returning or using Exit cancels them."), style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
                                            if (!notificationReady) TextButton(onClick = {
                                                try { context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) }
                                                catch (_: Exception) { vm.setHorrorNotifications(false) }
                                            }, modifier = Modifier.testTag("horror_notification_settings")) { Text(t("Android 알림 설정", "Android notification settings")) }
                                            if (notificationFailed) Text(t("이야기 알림을 준비하지 못했어요. Android 설정을 확인해 주세요.", "Story notice could not be prepared. Check Android settings."), color = MiraPalette.Rose, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("horror_notification_error"))
                                        }
                                    }
                                }
                                SettingsPage.PRIVACY -> {
                                    val c = state.data.consent
                                    SettingsGroup(t("저장과 기억", "Storage & memory")) {
                                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                                            ConsentSetting(MiraIcons.Shield, t("대화 저장", "Save conversations"), t("현재·이후 대화를 암호화 저장 · 끄면 대화·기억 삭제", "Encrypt current and future chat · turning off deletes chat and memories"), c.history, "consent_history", state.loaded) { vm.setConsent(ConsentScope.HISTORY, it) }
                                            ConsentSetting(MiraIcons.Bookmark, t("내가 고른 기억", "Memories I choose"), t("직접 고른 발언 저장 · 끄면 저장된 기억 삭제", "Save statements you choose · turning off deletes saved memories"), c.memory, "consent_memory", state.loaded && c.history) { vm.setConsent(ConsentScope.MEMORY, it) }
                                            ConsentSetting(MiraIcons.Chat, t("대화 속 회상", "Recall in conversation"), t("허용한 기억을 로컬 대화에서 떠올리기", "Recall approved memories in local dialogue"), c.recall, "consent_recall", state.loaded && c.memory) { vm.setConsent(ConsentScope.RECALL, it) }
                                        }
                                    }
                                    Text(t("기억 저장만 꺼도 저장된 기억은 삭제되지만 대화 원문은 유지돼요. 회상만 끄면 기억은 유지돼요. 기억 저장에는 원문 출처 보존을 위한 대화 저장이 필요해요. 선택 권한 없이도 두 모드를 이용할 수 있어요.", "Turning memory saving off deletes saved memories but keeps chat. Turning only recall off keeps memories. Saving memories needs their original chat source. Both chat modes remain available without optional permissions."), style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
                                    SettingsGroup(t("기기 내 보안 문서", "Secure local documents")) {
                                        SettingsRow(MiraIcons.Shield, t("텍스트·로그 가리기", "Redact text & logs"),
                                            t("가린 사본 확인 후 복사", "Preview and copy a masked version"),
                                            "privacy_log_filter", { navigate(SettingsPage.SHARE_FILTER) })
                                        SettingsRule()
                                        SettingsRow(MiraIcons.Shield, t("보안 문서 검토", "Review a secure document"),
                                            t("PDF·텍스트를 기기에서 검토해요", "Review PDF and text files locally"),
                                            "open_secure_document", { documentsOpen = true })
                                    }
                                    SettingsGroup(t("사진 및 공유", "Photos & sharing")) {
                                        SettingsRow(
                                            MiraIcons.Shield,
                                            t("공유 전 개인정보 가리기", "Hide personal details before sharing"),
                                            t("스크린샷에서 가릴 부분 찾기", "Find areas to mask in a screenshot"),
                                            "settings_redact_screenshot",
                                            { redaction = ScreenshotRedactionState() },
                                        )
                                    }
                                    if (BuildConfig.CLOUD_ENABLED) SettingsGroup(t("클라우드 서사", "Cloud story")) {
                                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                            ConsentSetting(MiraIcons.Spark, t("클라우드 서사 허용", "Allow cloud story"), t("채팅에서 시작된 허구 연출에 추상 상태 사용", "Use abstract state for fictional effects triggered by chat"), c.cloudStory, "consent_cloud", state.loaded) { vm.setConsent(ConsentScope.CLOUD_STORY, it) }
                                            val hasReply = state.data.messages.any { it.role == com.aislebyte.core.Role.MIRA }
                                            OutlinedButton(onClick = vm::requestCloud,
                                                enabled = state.loaded && !state.demo && c.cloudStory && c.horror && state.data.stage == Stage.OBSESSION &&
                                                    state.data.intensity > 0 && !state.busy && state.effect == null && hasReply) {
                                                Text(t("추상 서사 1회 요청", "Request one abstract story"))
                                            }
                                            if (!hasReply) Text(t("MIRA의 답변이 생긴 뒤 요청할 수 있어요.", "You can request a story after MIRA replies."),
                                                style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
                                        }
                                    }
                                    SettingsGroup(t("데이터 관리", "Data management")) {
                                        SettingsRow(MiraIcons.Bookmark, t("기억 살펴보기", "Review saved memories"), t("직접 확인하고 수정하거나 삭제해요", "Review, correct or delete your memories"), "privacy_memories", { navigate(SettingsPage.MEMORIES) })
                                        SettingsRule()
                                        SettingsRow(MiraIcons.Trash, t("이 방의 대화와 기억 삭제", "Delete this room's chat and memories"), t("삭제 전 한 번 더 확인해요", "You will be asked to confirm"), "delete_all", deleteAll, destructive = true, enabled = state.loaded)
                                    }
                                }
                                SettingsPage.DATA -> DataConnectionsContent(state, availability, voice.enabled, checkingAi, vm::refreshAvailability, { navigate(SettingsPage.MEMORIES) }, { navigate(SettingsPage.PRIVACY) }, { navigate(SettingsPage.USAGE) }, { navigate(SettingsPage.VOICE) })
                                SettingsPage.ABOUT -> {
                                    Text(appName, style = MaterialTheme.typography.headlineSmall)
                                    Text(stringResource(R.string.app_full_name), style = MaterialTheme.typography.bodyMedium, color = MiraPalette.Muted)
                                    Text(t("버전 ${BuildConfig.VERSION_NAME}", "Version ${BuildConfig.VERSION_NAME}"), color = MiraPalette.Muted)
                                    SettingsGroup(t("대화 처리", "Conversation processing")) {
                                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                            Text(if (state.demo) t("스크립트 데모 사용 중", "Scripted demo is active") else availabilityLabel(availability, t), style = MaterialTheme.typography.bodyMedium)
                                            Text(t("실제 AI 응답과 스크립트 데모는 대화에서 구분해 표시해요. 개인 대화를 자동으로 클라우드에 보내지 않아요.", "Chat labels distinguish real AI from scripted demo responses. Private dialogue is never automatically sent to the cloud."), style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
                                            Text(if (BuildConfig.CLOUD_ENABLED) t("클라우드 서사는 별도 동의 후 추상 상태만 사용해요.", "Cloud story uses abstract state only after separate consent.") else t("이 빌드에서는 클라우드 서사가 꺼져 있어요.", "Cloud story is disabled in this build."), style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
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
private fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, Modifier.padding(start = 12.dp).semantics { heading() }, style = MaterialTheme.typography.labelLarge, color = MiraPalette.Muted)
        Surface(shape = RoundedCornerShape(18.dp), color = MiraPalette.Panel, border = BorderStroke(.5.dp, MiraPalette.Line.copy(alpha = .65f))) {
            Column(Modifier.fillMaxWidth(), content = content)
        }
    }
}

@Composable
private fun SettingsRule() { HorizontalDivider(Modifier.padding(start = 66.dp), color = MiraPalette.Line.copy(alpha = .6f)) }

@Composable
private fun SettingsRow(icon: ImageVector, title: String, summary: String, tag: String, action: () -> Unit, destructive: Boolean = false, enabled: Boolean = true) {
    Surface(onClick = action, enabled = enabled, color = MiraPalette.Panel, modifier = Modifier.fillMaxWidth().testTag(tag)) {
        Row(Modifier.defaultMinSize(minHeight = 64.dp).padding(horizontal = 16.dp, vertical = 9.dp).alpha(if (enabled) 1f else .5f),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            val iconColor = if (destructive) MiraPalette.Rose else MiraPalette.Sage
            Box(Modifier.size(36.dp).background(iconColor.copy(alpha = .10f), RoundedCornerShape(11.dp)),
                contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(20.dp), tint = iconColor)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, color = if (destructive) MiraPalette.Rose else MiraPalette.Text)
                Text(summary, style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
            }
            Icon(MiraIcons.Chevron, null, Modifier.size(16.dp).rotate(-90f), tint = MiraPalette.Muted)
        }
    }
}

@Composable
private fun ConsentSetting(icon: ImageVector, title: String, description: String, checked: Boolean, tag: String, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().alpha(if (enabled) 1f else .5f).toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange).testTag(tag), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(icon, null, Modifier.size(16.dp), tint = MiraPalette.Sage)
                Text(title, style = MaterialTheme.typography.bodyMedium)
            }
            Text(description, style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
        }
        Switch(checked, null, enabled = enabled)
    }
}

