package com.aislebyte.mira.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aislebyte.mira.MiraViewModel
import com.aislebyte.mira.avatar.*

@Composable
internal fun AvatarSettingsContent(vm: MiraViewModel, ko: Boolean, questionnaireState: MutableState<Boolean>) {
    val state by vm.avatarState.collectAsStateWithLifecycle()
    val homeShortcut by vm.homeShortcutState.collectAsStateWithLifecycle()
    var questionnaire by questionnaireState
    var lastApplication by rememberSaveable { mutableLongStateOf(state.applicationRevision) }
    LaunchedEffect(state.applicationRevision) {
        if(lastApplication!=state.applicationRevision) { questionnaire=false;lastApplication=state.applicationRevision }
    }
    Column(Modifier.fillMaxSize().padding(top = 12.dp)) {
        if(questionnaire) AvatarQuestionnaireContent(state,vm.avatarCloudAvailable,ko,vm::updateAvatarPreferences,vm::setAvatarQuestionStep,vm::setAvatarConsent,vm::generateAvatarCandidates,vm::selectAvatarCandidate,vm::applyAvatar,
            {vm.cancelAvatar();questionnaire=false},vm::cancelAvatar,Modifier.fillMaxWidth().weight(1f),
            photoPicker = { AvatarPhotoPicker(ko, !state.busy, vm::importAvatar) })
        else {
        OutlinedButton(onClick={vm.setAvatarQuestionStep(0);questionnaire=true},enabled=state.loaded,modifier=Modifier.fillMaxWidth().padding(horizontal=24.dp).testTag("avatar_questionnaire")) { Text(if(ko) "취향 질문으로 후보 3장 만들기" else "Create three portraits with a few questions") }
        AvatarPanelContent(state, vm.avatarCloudAvailable, ko, vm::setAvatarConsent, vm::generateAvatar, vm::applyAvatar, vm::resetAvatar, vm::cancelAvatar,
            Modifier.fillMaxWidth().weight(1f).imePadding(), retry = vm::retryAvatarLoad,
            photoPicker = { AvatarPhotoPicker(ko, !state.busy && state.loaded, vm::importAvatar) },
            extraContent = {
                if (vm.avatarController.directedPortraitAvailable)
                    DirectedPortraitControl(state, ko, vm::prepareDirectedPortrait, vm::setAvatarConsent,
                        vm::cancelDirectedPortrait, vm::selectHorrorCandidate)
                HomeShortcutControls(homeShortcut,state.loaded && state.active!=null,ko,vm::pinHomeShortcut,vm::setHomeShortcutHorror,vm::previewHomeShortcutHorror,vm::restoreHomeShortcut) })
        }
    }
}

@Composable
internal fun DirectedPortraitControl(state: AvatarCreationState, ko: Boolean, prepare: (AvatarImage) -> Unit,
    setConsent: ((Boolean) -> Unit)? = null, cancel: () -> Unit = {}, selectCandidate: (Int) -> Unit = {}) {
    val image = state.active?.takeIf { it.cloudGenerated } ?: return
    var confirm by remember(image, state.consent, state.busy, state.directing) { mutableStateOf(false) }
    val enabled = state.consent && !state.busy && !state.directing && state.preview == null
    val preparedHorror = state.expressions[AvatarExpression.HORROR_NEUTRAL]
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            if (ko) "공포 연출 이미지 (클라우드)" else "Glitch portrait (Cloud)",
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            if (ko) "지금 아바타로 글리치 장면용 이미지를 클라우드에서 만들어요."
            else "Generates a glitch-scene portrait of your current avatar in the cloud.",
            style = MaterialTheme.typography.bodySmall,
            color = MiraPalette.Muted,
        )
        if (setConsent != null && !state.consent) TextButton(onClick = { setConsent(true) }, enabled = !state.busy) {
            Text(if (ko) "클라우드 이미지 생성 동의" else "Allow cloud image generation")
        }
        if (state.directing) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            val finished = state.batchFinished
            Text(
                if (finished != null) {
                    if (ko) "후보를 만들고 있어요 ($finished/$HORROR_CANDIDATES). 이 화면이나 앱을 나가도 계속 진행해요."
                    else "Creating candidates ($finished/$HORROR_CANDIDATES). This continues even if you leave this screen or the app."
                } else if (ko) "만들고 있어요. 이 화면이나 앱을 나가도 계속 진행해요."
                else "Creating it now. This continues even if you leave this screen or the app.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.testTag("avatar_directed_progress"),
            )
            TextButton(onClick = cancel, modifier = Modifier.testTag("avatar_directed_cancel")) {
                Text(if (ko) "만들기 취소" else "Cancel generation")
            }
        }
        if (state.notice == AvatarNotice.DIRECTION_FAILED || state.notice == AvatarNotice.DIRECTED_IMAGE_FAILED) {
            Text(if (ko) "공포 초상화를 만들지 못했어요. 다시 시도할 수 있어요."
                else "Couldn't create the glitch portrait. You can try again.", color = MiraPalette.Rose)
        }
        if (preparedHorror != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AvatarRoundPreview(
                    preparedHorror,
                    if (ko) "준비된 공포 연출 이미지" else "Prepared glitch portrait",
                    Modifier.size(60.dp).testTag("avatar_directed_preview"),
                )
                Text(
                    if (ko) "공포 연출 이미지가 준비되어 있어요." else "Your glitch portrait is ready.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MiraPalette.Sage,
                )
            }
        }
        if (state.horrorCandidates.isNotEmpty()) {
            Text(if (ko) "글리치 장면마다 이미지를 차례로 보여 줘요. 고른 이미지가 다음 장면에 먼저 나와요."
                else "Glitch scenes show these in turn. The one you choose appears next.",
                style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).testTag("avatar_horror_candidates"),
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                state.horrorCandidates.forEachIndexed { index, candidate ->
                    val selected = preparedHorror?.png?.contentEquals(candidate.png) == true
                    Box(
                        Modifier
                            .selectable(selected, role = androidx.compose.ui.semantics.Role.RadioButton) { selectCandidate(index) }
                            .border(2.dp, if (selected) MiraPalette.Sage else Color.Transparent, CircleShape)
                            .padding(4.dp)
                            .testTag("avatar_horror_candidate_$index"),
                    ) {
                        AvatarRoundPreview(candidate, if (ko) "공포 후보 ${index + 1}" else "Glitch candidate ${index + 1}",
                            Modifier.size(60.dp))
                    }
                }
            }
        }
        OutlinedButton(
            onClick = { confirm = true },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().testTag("avatar_directed_portrait"),
        ) {
            Text(
                if (preparedHorror != null) {
                    if (ko) "공포 연출 이미지 다시 만들기" else "Regenerate glitch portrait"
                } else {
                    if (ko) "감독에게 글리치 초상화 맡기기" else "Create a glitch portrait"
                },
            )
        }
    }
    if (confirm && enabled) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text(if (ko) "글리치 초상화를 만들까요?" else "Create a glitch portrait?") },
        text = { Text(if (ko) "지금 AI 초상화를 클라우드로 보내 기괴한 모습 한 장을 만들고, 글리치 장면의 공포 표정을 바꿔요. 앱을 나가도 계속 만들며, 비용이 들 수 있어요."
            else "Your AI portrait is sent to the cloud to make one unsettling image, which replaces the eerie glitch expression. It continues if you leave the app and may incur charges.") },
        confirmButton = { Button(onClick = { confirm = false; prepare(image) },
            modifier = Modifier.testTag("avatar_directed_confirm")) { Text(if (ko) "초상화 보내고 만들기" else "Send portrait and create") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(if (ko) "취소" else "Cancel") } })
}

internal fun avatarServerMessage(notice: AvatarNotice, ko: Boolean): String {
    val quota = notice == AvatarNotice.QUOTA_EXCEEDED
    return when {
        quota && ko -> "이미지 사용 한도에 도달했어요. 나중에 다시 시도해 주세요."
        quota -> "The image limit has been reached. Try again later."
        ko -> "이미지 서버에 연결하지 못했어요. 잠시 뒤 다시 시도해 주세요."
        else -> "Couldn't reach the image server. Try again shortly."
    }
}

@Composable
fun AvatarPanelContent(state: AvatarCreationState, cloudAvailable: Boolean, ko: Boolean, consent: (Boolean) -> Unit, generate: (AvatarRequest) -> Unit,
                       apply: () -> Unit, reset: () -> Unit, cancel: () -> Unit, modifier: Modifier = Modifier, retry: () -> Unit = {}, extraContent: @Composable () -> Unit = {}, photoPicker: @Composable () -> Unit = {}) {
    fun text(korean: String, english: String) = if (ko) korean else english
    var style by rememberSaveable { mutableStateOf(AvatarStyle.ILLUSTRATION) }
    var customStyle by rememberSaveable { mutableStateOf("") }
    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if(!state.loaded && state.notice==AvatarNotice.STORAGE_FAILED) {
            OutlinedButton(onClick=retry,modifier=Modifier.fillMaxWidth().testTag("avatar_retry_load")) { Text(text("외형 다시 불러오기","Retry loading avatar")) }
        }
        photoPicker()
        state.localPreview?.let { photo ->
            LocalAvatarPreviewContent(photo, ko)
            Button(onClick = apply, enabled = !state.busy, modifier = Modifier.fillMaxWidth().testTag("avatar_apply_photo")) {
                Text(text("이 얼굴 적용", "Use this portrait"))
            }
        }
        Text(text("그림 스타일", "Portrait style"), style = MaterialTheme.typography.titleSmall)
        for (row in AvatarStyle.entries.chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (option in row) FilterChip(
                selected = style == option,
                enabled = !state.busy,
                onClick = { style = option },
                modifier = Modifier.weight(1f).testTag("avatar_style_${option.name}"),
                label = { Text(avatarChoiceLabel(option, ko)) },
            )
        }
        if (style == AvatarStyle.CUSTOM) {
            OutlinedTextField(
                value = customStyle,
                onValueChange = { customStyle = it.filter { c -> !c.isISOControl() }.take(36) },
                enabled = !state.busy,
                singleLine = true,
                label = { Text(text("원하는 그림 스타일 입력", "Describe the art style")) },
                placeholder = { Text(text("예: 따뜻한 유화 초상화", "e.g., warm oil painting")) },
                modifier = Modifier.fillMaxWidth().testTag("avatar_style_custom_input"),
            )
        }
        Text(text("선택한 그림 스타일로 가상의 성인 캐릭터를 만들어요. 머리와 눈매 등은 취향 질문에서 고를 수 있어요.",
            "Create a fictional adult character in the selected style. Use the questionnaire to choose hair, eyes and other features."),
            style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
        Row(Modifier.fillMaxWidth().toggleable(state.consent, enabled = state.loaded && !state.busy, role = androidx.compose.ui.semantics.Role.Checkbox, onValueChange = consent).testTag("avatar_consent"), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = state.consent, onCheckedChange = null, enabled = state.loaded && !state.busy)
            Text(text("이미지 생성을 위해 외형 선택지를 Firebase에 보내기", "Allow sending appearance choices to Firebase to generate an image"), style = MaterialTheme.typography.bodyMedium)
        }
        if (!cloudAvailable) Text(text("클라우드 이미지 생성 설정이 필요해요. 현재 아바타는 그대로 사용할 수 있어요.", "Cloud image generation needs setup. Your current avatar remains available."), modifier = Modifier.testTag("avatar_setup_notice"), color = MiraPalette.Muted)
        Text(text("클라우드 생성에는 비용이 발생할 수 있어요. 한 번 누르면 이미지 한 장을 요청해요.", "Cloud generation may incur charges. Each tap generates one image."), style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
        Button(onClick = { generate(AvatarRequest(AvatarPreferences(style = style, customStyle = customStyle))) }, enabled = state.loaded && state.consent && cloudAvailable && !state.busy,
            modifier = Modifier.fillMaxWidth().testTag("avatar_generate")) {
            Text(if (state.preview != null && state.localPreview == null) text("마음에 안 들면 다시 생성", "Regenerate image") else text("이미지 생성", "Generate image"))
        }
        if (state.busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            TextButton(onClick = cancel, modifier = Modifier.testTag("avatar_cancel")) { Text(text("생성 취소", "Cancel generation")) }
        }
        state.preview?.takeIf { state.localPreview == null }?.let { image ->
            AvatarRoundPreview(image, text("적용할 얼굴 미리보기", "Portrait preview"),
                Modifier.size(180.dp).align(Alignment.CenterHorizontally).testTag("avatar_preview"))
            Text(text("아직 적용되지 않은 미리보기예요.", "This preview has not been applied yet."), style = MaterialTheme.typography.bodySmall)
            Button(onClick = apply, enabled = !state.busy, modifier = Modifier.fillMaxWidth().testTag("avatar_apply")) { Text(text("이 이미지 적용", "Use this image")) }
        }
        if (state.notice != AvatarNotice.NONE) Text(when (state.notice) {
            AvatarNotice.CONSENT_REQUIRED -> text("외형 선택지 전송을 먼저 허용해 주세요.", "Allow sending appearance choices first.")
            AvatarNotice.SETUP_REQUIRED -> text("이 버전에는 이미지 생성이 준비되지 않았어요.", "Image generation isn't set up in this version.")
            AvatarNotice.OFFLINE -> text("인터넷 연결을 확인한 뒤 다시 시도해 주세요.", "Check your internet connection and try again.")
            AvatarNotice.AUTH_FAILED -> avatarServerMessage(AvatarNotice.AUTH_FAILED, ko)
            AvatarNotice.QUOTA_EXCEEDED -> avatarServerMessage(AvatarNotice.QUOTA_EXCEEDED, ko)
            AvatarNotice.BLOCKED -> text("안전 정책으로 이미지를 만들지 못했어요. 그림 스타일을 바꿔 다시 시도해 주세요.", "Safety filters blocked image generation. Try a different style.")
            AvatarNotice.DIRECTION_FAILED -> text("감독의 연출안을 받지 못했어요.", "Couldn't generate a visual concept. Try again.")
            AvatarNotice.DIRECTED_IMAGE_FAILED -> text("감독은 연출을 구상했지만 초상화를 완성하지 못했어요. 현재 표정을 계속 사용해요.", "The concept was ready, but the portrait couldn't be completed. Your current expression is still in use.")
            AvatarNotice.GENERATION_FAILED -> text("이미지를 만들지 못했어요. 그림 스타일을 바꾸거나 다시 시도해 주세요.", "Couldn't generate an image. Change the portrait style or try again.")
            AvatarNotice.STORAGE_FAILED -> text("이미지를 저장하거나 불러오지 못했어요. 다시 시도해 주세요.", "Couldn't save or load the image. Please try again.")
            AvatarNotice.CANCELLED -> text("새 이미지 요청을 취소했어요.", "Image request canceled.")
            AvatarNotice.TIMED_OUT -> text("생성이 지연되어 기다리기를 멈췄어요.", "Stopped waiting because generation took too long.")
            AvatarNotice.NONE -> ""
        }, color = MiraPalette.Muted, modifier = Modifier.testTag("avatar_notice"))
        extraContent()
        OutlinedButton(onClick = reset, modifier = Modifier.fillMaxWidth().testTag("avatar_reset")) { Text(text("기본 아바타로 돌아가기", "Return to default avatar")) }
    }
}


