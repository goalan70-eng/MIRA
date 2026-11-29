package com.aislebyte.mira.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aislebyte.mira.avatar.*

internal fun avatarChoiceLabel(value: Enum<*>, ko: Boolean): String {
    fun t(k: String, e: String) = if (ko) k else e
    return when (value) {
        AvatarGender.WOMAN -> t("여성적인 모습", "Feminine")
        AvatarGender.MAN -> t("남성적인 모습", "Masculine")
        AvatarGender.ANDROGYNOUS -> t("중성적인 모습", "Neutral look")
        AvatarGender.CUSTOM -> t("직접 입력", "Custom")
        AvatarMood.GENTLE -> t("다정하고 편안한", "Warm & gentle")
        AvatarMood.BRIGHT -> t("밝고 장난스러운", "Bright & playful")
        AvatarMood.CALM -> t("차분하고 지적인", "Calm & thoughtful")
        AvatarMood.MYSTERIOUS -> t("도도하고 신비로운", "Poised & mysterious")
        AvatarMood.CUSTOM -> t("직접 입력", "Custom")
        AvatarHair.SHORT -> t("짧은 머리", "Short")
        AvatarHair.BOB -> t("단발머리", "Bob")
        AvatarHair.MEDIUM -> t("중간 길이", "Medium length")
        AvatarHair.LONG -> t("긴 머리", "Long")
        AvatarHair.CUSTOM -> t("직접 입력", "Custom")
        AvatarHairColor.BLACK -> t("검정", "Black")
        AvatarHairColor.BROWN -> t("갈색", "Brown")
        AvatarHairColor.BLONDE -> t("금발", "Blonde")
        AvatarHairColor.SILVER -> t("은빛", "Silver")
        AvatarHairColor.COLORFUL -> t("개성 있는 색", "Colorful")
        AvatarHairColor.CUSTOM -> t("직접 입력", "Custom")
        AvatarEyes.SOFT -> t("부드럽고 다정한", "Soft & kind")
        AvatarEyes.LIVELY -> t("생기 있고 또렷한", "Lively & bright")
        AvatarEyes.SHARP -> t("선명하고 시크한", "Sharp & cool")
        AvatarEyes.DREAMY -> t("몽환적이고 그윽한", "Dreamy & deep")
        AvatarEyes.CUSTOM -> t("직접 입력", "Custom")
        AvatarOutfit.CASUAL -> t("편안한 캐주얼", "Everyday casual")
        AvatarOutfit.SMART -> t("깔끔하고 단정한", "Smart & polished")
        AvatarOutfit.COZY -> t("포근한 니트", "Cozy knitwear")
        AvatarOutfit.FUTURISTIC -> t("미래적인 스타일", "Futuristic")
        AvatarOutfit.CUSTOM -> t("직접 입력", "Custom")
        AvatarStyle.ILLUSTRATION -> t("일러스트", "Illustration")
        AvatarStyle.ANIME -> t("애니메이션풍", "Anime")
        AvatarStyle.WATERCOLOR -> t("수채화", "Watercolor")
        AvatarStyle.THREE_D -> t("3D 캐릭터", "3D character")
        AvatarStyle.REALISTIC -> t("실사풍", "Realistic")
        AvatarStyle.CUSTOM -> t("직접 입력", "Custom")
        else -> t("직접 입력", "Custom")
    }
}

private fun summaryChoiceText(choice: Enum<*>, customValue: String, ko: Boolean): String {
    val label = avatarChoiceLabel(choice, ko)
    val isCustom = choice.name == "CUSTOM"
    val clean = sanitizeAvatarCustomInput(customValue)
    return if (isCustom && clean.isNotEmpty()) clean else label
}

@Composable
fun AvatarQuestionnaireContent(
    state: AvatarCreationState,
    cloudAvailable: Boolean,
    ko: Boolean,
    update: (AvatarPreferences) -> Unit,
    step: (Int) -> Unit,
    consent: (Boolean) -> Unit,
    generate: (AvatarPreferences) -> Unit,
    select: (Int) -> Unit,
    apply: () -> Unit,
    skip: () -> Unit,
    cancel: () -> Unit,
    modifier: Modifier = Modifier,
    exit: (() -> Unit)? = null,
    changeLanguage: (() -> Unit)? = null,
    photoPicker: (@Composable () -> Unit)? = null,
) {
    fun t(k: String, e: String) = if (ko) k else e
    val appearance = LocalAppearanceSettings.current
    val terminal = appearance.terminalChat
    val bodyFont = terminalFontFamily(appearance)
    val cardCorner = if (terminal) 2.dp else 16.dp
    val buttonShape = RoundedCornerShape(if (terminal) 2.dp else 14.dp)
    val page = state.questionStep
    val prefs = state.preferences
    val scroll = rememberScrollState()
    LaunchedEffect(page) { scroll.scrollTo(0) }
    BackHandler { if (state.busy) cancel() else if (page > 0) step(page - 1) else (exit ?: skip)() }

    Surface(color = MiraPalette.Ink, contentColor = MiraPalette.Text, modifier = modifier.testTag("avatar_onboarding")) {
        Column(Modifier.fillMaxSize().widthIn(max = 720.dp).padding(horizontal = 20.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (terminal) "MIRA // AVATAR" else "MIRA",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = if (terminal) FontFamily.Monospace else MaterialTheme.typography.titleLarge.fontFamily,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = if (terminal) MiraPalette.Sage else MiraPalette.Text,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = skip,
                    enabled = !state.busy,
                    modifier = Modifier.testTag("onboarding_skip"),
                ) { Text(if (exit != null) t("채팅으로 이동", "Go to chat") else t("나중에 하기", "Maybe later"), fontFamily = bodyFont) }
            }
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    t("나만의 MIRA를 만나는 시간", "Meet your MIRA"),
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = bodyFont),
                    color = MiraPalette.Muted,
                    modifier = Modifier.weight(1f),
                )
                if (changeLanguage != null) TextButton(
                    onClick = changeLanguage,
                    enabled = !state.busy,
                    modifier = Modifier.testTag("onboarding_language"),
                ) { Text(if (ko) "EN" else "한국어", fontFamily = bodyFont) }
                Text(
                    if (terminal) "[${page + 1}/6]" else "${page + 1} / 6",
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = if (terminal) FontFamily.Monospace else bodyFont),
                    color = MiraPalette.Muted,
                )
            }
            LinearProgressIndicator(progress = { (page + 1) / 6f }, modifier = Modifier.fillMaxWidth())
            Column(Modifier.weight(1f).verticalScroll(scroll).padding(vertical = 22.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Text(
                    when (page) {
                        0 -> t("어떤 모습에 마음이 가나요?", "What kind of look feels right?")
                        1 -> t("어떤 분위기를 좋아하나요?", "What atmosphere draws you in?")
                        2 -> t("헤어스타일을 골라볼까요?", "Let's choose a hairstyle")
                        3 -> t("기억에 남을 디테일을 골라요", "Choose the details you'll remember")
                        4 -> t("어떤 그림으로 만나고 싶나요?", "How would you like MIRA to look?")
                        else -> t("세 가지 모습으로 만나보세요", "Meet three possible MIRAs")
                    },
                    style = MaterialTheme.typography.headlineSmall.copy(fontFamily = bodyFont),
                )
                when (page) {
                    0 -> {
                        if (!cloudAvailable) Text(
                            t(
                                "이 버전은 새 이미지를 생성할 수 없어요. 내 사진을 고르거나 기본 아바타로 채팅을 시작하세요.",
                                "Image generation is off in this build. Choose your own photo or start chatting with the default avatar.",
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.testTag("avatar_local_choices"),
                        )
                        photoPicker?.invoke()
                        if (state.busy && photoPicker != null) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                        }
                        state.localPreview?.let { photo ->
                            LocalAvatarPreviewContent(photo, ko)
                            Button(onClick = apply, enabled = !state.busy, modifier = Modifier.fillMaxWidth().testTag("onboarding_photo_apply")) {
                                Text(t("이 얼굴 사용하기", "Use this face"))
                            }
                        }
                        if (state.notice == AvatarNotice.STORAGE_FAILED && photoPicker != null) {
                            Text(t("사진을 열 수 없어요. 다른 이미지를 골라 주세요.", "Could not open the image. Try a different one."))
                        }
                        Text(
                            t("MIRA의 외형만 선택해요. 어떤 모습이든 성인인 가상의 인물로 만들어요.", "Choose MIRA's appearance. Every portrait depicts an original fictional adult."),
                            color = MiraPalette.Muted,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        AvatarChoices(onboardingGenderChoices, prefs.gender, ko, "gender", !state.busy) { update(prefs.copy(gender = it)) }
                        if (prefs.gender == AvatarGender.CUSTOM) {
                            CustomChoiceField(
                                value = prefs.customGender,
                                label = t("원하는 외형을 직접 입력하세요", "Describe the look you want"),
                                placeholder = t("예: 부드러운 인상의 성인", "e.g., gentle adult features"),
                                tag = "onboarding_gender_custom_input",
                                enabled = !state.busy,
                            ) { update(prefs.copy(customGender = it)) }
                        }
                    }
                    1 -> {
                        Text(
                            t("첫인상과 표정에 반영할 분위기예요. 대화 모드는 바꾸지 않아요.", "This shapes the portrait's expression and first impression. It does not change chat modes."),
                            color = MiraPalette.Muted,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        AvatarChoices(onboardingMoodChoices, prefs.mood, ko, "mood", !state.busy) { update(prefs.copy(mood = it)) }
                        if (prefs.mood == AvatarMood.CUSTOM) {
                            CustomChoiceField(
                                value = prefs.customMood,
                                label = t("원하는 분위기를 직접 입력하세요", "Describe the atmosphere"),
                                placeholder = t("예: 신비롭고 차분한 분위기", "e.g., poised and mysterious"),
                                tag = "onboarding_mood_custom_input",
                                enabled = !state.busy,
                            ) { update(prefs.copy(customMood = it)) }
                        }
                    }
                    2 -> {
                        Text(t("머리 길이", "Hair length"), style = MaterialTheme.typography.titleMedium)
                        AvatarChoices(onboardingHairChoices, prefs.hair, ko, "hair", !state.busy) { update(prefs.copy(hair = it)) }
                        if (prefs.hair == AvatarHair.CUSTOM) {
                            CustomChoiceField(
                                value = prefs.customHair,
                                label = t("원하는 머리 길이를 직접 입력하세요", "Describe the hairstyle"),
                                placeholder = t("예: 웨이브 단발머리", "e.g., wavy bob"),
                                tag = "onboarding_hair_custom_input",
                                enabled = !state.busy,
                            ) { update(prefs.copy(customHair = it)) }
                        }
                        Text(t("머리 색", "Hair color"), style = MaterialTheme.typography.titleMedium)
                        AvatarChoices(onboardingHairColorChoices, prefs.hairColor, ko, "color", !state.busy) { update(prefs.copy(hairColor = it)) }
                        if (prefs.hairColor == AvatarHairColor.CUSTOM) {
                            CustomChoiceField(
                                value = prefs.customHairColor,
                                label = t("원하는 머리 색을 직접 입력하세요", "Describe the hair color"),
                                placeholder = t("예: 짙은 남색 또는 금발", "e.g., deep navy or warm blonde"),
                                tag = "onboarding_color_custom_input",
                                enabled = !state.busy,
                            ) { update(prefs.copy(customHairColor = it)) }
                        }
                    }
                    3 -> {
                        Text(t("어떤 눈매가 좋나요?", "What kind of eyes do you like?"), style = MaterialTheme.typography.titleMedium)
                        AvatarChoices(onboardingEyesChoices, prefs.eyes, ko, "eyes", !state.busy) { update(prefs.copy(eyes = it)) }
                        if (prefs.eyes == AvatarEyes.CUSTOM) {
                            CustomChoiceField(
                                value = prefs.customEyes,
                                label = t("원하는 눈매를 직접 입력하세요", "Describe the eyes"),
                                placeholder = t("예: 몽환적이고 깊은 눈매", "e.g., dreamy deep eyes"),
                                tag = "onboarding_eyes_custom_input",
                                enabled = !state.busy,
                            ) { update(prefs.copy(customEyes = it)) }
                        }
                        Text(t("어떤 옷차림이 어울릴까요?", "What should MIRA wear?"), style = MaterialTheme.typography.titleMedium)
                        AvatarChoices(onboardingOutfitChoices, prefs.outfit, ko, "outfit", !state.busy) { update(prefs.copy(outfit = it)) }
                        if (prefs.outfit == AvatarOutfit.CUSTOM) {
                            CustomChoiceField(
                                value = prefs.customOutfit,
                                label = t("원하는 옷차림을 직접 입력하세요", "Describe the outfit"),
                                placeholder = t("예: 검은 터틀넥 자켓", "e.g., sleek futuristic jacket"),
                                tag = "onboarding_outfit_custom_input",
                                enabled = !state.busy,
                            ) { update(prefs.copy(customOutfit = it)) }
                        }
                    }
                    4 -> {
                        AvatarChoices(onboardingStyleChoices, prefs.style, ko, "style", !state.busy) { update(prefs.copy(style = it)) }
                        if (prefs.style == AvatarStyle.CUSTOM) {
                            CustomChoiceField(
                                value = prefs.customStyle,
                                label = t("원하는 그림 스타일을 직접 입력하세요", "Describe the art style"),
                                placeholder = t("예: 따뜻한 수채화 또는 3D 캐릭터", "e.g., warm watercolor or 3D character"),
                                tag = "onboarding_style_custom_input",
                                enabled = !state.busy,
                            ) { update(prefs.copy(customStyle = it)) }
                        }
                    }
                    5 -> {
                        Surface(
                            color = MiraPalette.Card,
                            shape = RoundedCornerShape(cardCorner),
                            border = BorderStroke(if (terminal) 1.dp else .5.dp, MiraPalette.Line.copy(alpha = .7f)),
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(t("당신이 고른 모습", "Your choices"), style = MaterialTheme.typography.titleSmall.copy(fontFamily = bodyFont))
                                val summary = listOf(
                                    summaryChoiceText(prefs.gender, prefs.customGender, ko),
                                    summaryChoiceText(prefs.mood, prefs.customMood, ko),
                                    summaryChoiceText(prefs.hair, prefs.customHair, ko),
                                    summaryChoiceText(prefs.hairColor, prefs.customHairColor, ko),
                                    summaryChoiceText(prefs.eyes, prefs.customEyes, ko),
                                    summaryChoiceText(prefs.outfit, prefs.customOutfit, ko),
                                    summaryChoiceText(prefs.style, prefs.customStyle, ko),
                                ).joinToString(" · ")
                                Text(summary, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = bodyFont), modifier = Modifier.testTag("onboarding_summary"))
                            }
                        }
                        if (cloudAvailable) {
                            Text(t("Firebase에는 여기서 고른 외형 선택지만 전달돼요.", "Firebase receives only the appearance choices shown here."), style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
                            Text(t("후보 3장은 최대 3회의 이미지 생성을 요청하며 비용이 발생할 수 있어요. 취소해도 이미 진행된 요청의 비용은 발생할 수 있어요.", "Three portraits request up to three image generations and may incur charges. Cancelling may not cancel charges for requests already started."), style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .toggleable(state.consent, enabled = !state.busy, role = Role.Checkbox, onValueChange = consent)
                                    .testTag("onboarding_consent"),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(checked = state.consent, onCheckedChange = null, enabled = !state.busy)
                                Text(t("외형 취향 전송과 후보 3장 생성 허용", "Allow sending these choices to generate three portraits"), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        if (!cloudAvailable) Text(t("이미지 생성 연결을 준비 중이에요. 나중에 설정에서 다시 만들 수 있어요.", "Image generation needs setup. You can return here from settings later."), color = MiraPalette.Muted, modifier = Modifier.testTag("onboarding_setup_notice"))
                        if (state.busy) {
                            val completed = state.candidates.count { it.status == AvatarCandidateStatus.READY || it.status == AvatarCandidateStatus.FAILED }
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                LinearProgressIndicator(
                                    progress = { (completed / 3f).coerceIn(0.08f, 1f) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Text(
                                    t(
                                        "MIRA의 모습을 만들고 있어요. $completed/3 · 모두 완성되면 고르거나 다시 만들 수 있어요.",
                                        "Creating MIRA's portraits ($completed/3). Wait for all three to finish, then choose or regenerate.",
                                    ),
                                    modifier = Modifier.testTag("onboarding_progress"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MiraPalette.Muted,
                                )
                            }
                        }
                        state.candidates.forEach { candidate ->
                            AvatarCandidateCard(candidate, state.selectedCandidate == candidate.index, !state.busy, ko) { select(candidate.index) }
                        }
                        if (photoPicker != null && (state.localPreview != null ||
                                (!state.busy && state.candidates.isNotEmpty() && state.candidates.none { it.status == AvatarCandidateStatus.READY }))) {
                            photoPicker.invoke()
                            state.localPreview?.let { photo ->
                                LocalAvatarPreviewContent(photo, ko)
                                Button(onClick = apply, enabled = !state.busy, modifier = Modifier.fillMaxWidth().testTag("onboarding_photo_apply")) {
                                    Text(t("이 얼굴 사용하기", "Use this face"))
                                }
                            }
                        }
                    }
                }
                val hasReady = state.candidates.any { it.status == AvatarCandidateStatus.READY }
                if (state.notice != AvatarNotice.NONE) Text(
                    when (state.notice) {
                        AvatarNotice.CONSENT_REQUIRED -> t("외형 취향 전송을 먼저 허용해 주세요.", "Allow sending appearance choices first.")
                        AvatarNotice.SETUP_REQUIRED -> t("Firebase 이미지 생성 설정 또는 API 활성화를 확인해 주세요.", "Check Firebase image generation setup and enabled APIs.")
                        AvatarNotice.OFFLINE -> t("인터넷 연결을 확인한 뒤 다시 시도해 주세요.", "Check your internet connection and try again.")
                        AvatarNotice.AUTH_FAILED -> t("Firebase 인증 또는 App Check 검증에 실패했어요. 디버그 빌드라면 이 기기의 App Check 디버그 토큰을 Firebase 콘솔에 등록해 주세요.", "Firebase auth or App Check failed. On debug builds, register this device's App Check debug token in Firebase Console.")
                        AvatarNotice.QUOTA_EXCEEDED -> t("Firebase 요금제 또는 할당량 제한으로 이미지를 만들지 못했어요. 클라우드 이미지 생성에는 Blaze 요금제와 가용 할당량이 필요해요.", "Image generation hit a Firebase billing or quota limit. Cloud image generation requires a Blaze plan with available quota.")
                        AvatarNotice.BLOCKED -> t("안전 정책으로 인해 이 조합의 이미지를 만들지 못했어요. 선택지를 조금 바꿔 다시 시도해 주세요.", "Safety filters blocked this combination. Adjust a choice and try again.")
                        AvatarNotice.DIRECTION_FAILED -> t("감독의 연출안을 받지 못했어요.", "The director could not provide a usable idea.")
                        AvatarNotice.DIRECTED_IMAGE_FAILED -> t("연출안은 준비됐지만 초상화를 완성하지 못했어요.", "The idea was ready, but the portrait could not be completed.")
                        AvatarNotice.GENERATION_FAILED -> if (hasReady) {
                            t("일부 후보를 만들지 못했어요. 완성된 모습을 고르거나 다시 만들 수 있어요.", "Some portraits could not be created. Choose a completed one or generate a new set.")
                        } else {
                            t("후보 이미지를 만들지 못했어요. 네트워크·Firebase 설정을 확인하거나 내 사진을 선택해 시작할 수 있어요.", "Could not create portrait candidates. Check network and Firebase setup, or choose your own photo.")
                        }
                        AvatarNotice.STORAGE_FAILED -> t("선택을 저장하지 못했어요. 다시 시도해 주세요.", "Could not save your choice. Please try again.")
                        AvatarNotice.CANCELLED -> t("생성을 중단했어요. 원할 때 다시 시작할 수 있어요.", "Generation stopped. You can start again when ready.")
                        AvatarNotice.TIMED_OUT -> t("일부 후보의 생성이 오래 걸려 기다리기를 멈췄어요.", "Stopped waiting for portraits that took too long.")
                        AvatarNotice.NONE -> ""
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MiraPalette.Rose,
                    modifier = Modifier.testTag("onboarding_notice"),
                )
            }
            HorizontalDivider(color = MiraPalette.Line)
            Row(Modifier.fillMaxWidth().imePadding().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (page > 0) TextButton(onClick = { step(page - 1) }, enabled = !state.busy, modifier = Modifier.testTag("onboarding_back")) { Text(t("이전", "Back")) }
                val hasReadyCandidate = state.candidates.any { it.status == AvatarCandidateStatus.READY }
                if (page == 0 && !cloudAvailable && exit != null) {
                    TextButton(onClick = { step(1) }, enabled = !state.busy, modifier = Modifier.testTag("onboarding_next")) {
                        Text(t("취향 설정", "Preferences"), fontFamily = bodyFont)
                    }
                    Button(onClick = skip, enabled = !state.busy, shape = buttonShape, modifier = Modifier.weight(1f).testTag("onboarding_start_chat")) {
                        Text(t("기본 아바타로 시작", "Start with default avatar"), fontFamily = bodyFont)
                    }
                } else if (page < 5) {
                    Button(onClick = { step(page + 1) }, enabled = !state.busy, shape = buttonShape, modifier = Modifier.weight(1f).testTag("onboarding_next")) { Text(t("다음", "Continue"), fontFamily = bodyFont) }
                } else if (state.busy) {
                    OutlinedButton(onClick = cancel, shape = buttonShape, modifier = Modifier.weight(1f).testTag("onboarding_cancel")) { Text(t("생성 중단", "Stop generation"), fontFamily = bodyFont) }
                } else if (state.candidates.isNotEmpty() && hasReadyCandidate) {
                    OutlinedButton(
                        onClick = { generate(prefs) },
                        enabled = cloudAvailable && state.consent,
                        shape = buttonShape,
                        modifier = Modifier.testTag("onboarding_regenerate"),
                    ) { Text(t("다시 만들기", "Regenerate"), fontFamily = bodyFont) }
                    Button(onClick = apply, enabled = state.preview != null, shape = buttonShape, modifier = Modifier.weight(1f).testTag("onboarding_apply")) {
                        Text(t("선택한 MIRA와 시작하기", "Start with this MIRA"), fontFamily = bodyFont)
                    }
                } else if (state.candidates.isNotEmpty()) {
                    Button(onClick = { generate(prefs) }, enabled = cloudAvailable && state.consent, shape = buttonShape, modifier = Modifier.weight(1f).testTag("onboarding_regenerate")) {
                        Text(t("후보 3장 다시 만들기", "Generate three new portraits"), fontFamily = bodyFont)
                    }
                } else if (!cloudAvailable) {
                    Button(onClick = skip, shape = buttonShape, modifier = Modifier.weight(1f).testTag("onboarding_continue")) {
                        Text(if (exit != null) t("채팅으로 이동", "Go to chat") else t("외형 설정으로 돌아가기", "Back to appearance"), fontFamily = bodyFont)
                    }
                } else {
                    Button(onClick = { generate(prefs) }, enabled = state.loaded && state.consent && cloudAvailable, shape = buttonShape, modifier = Modifier.weight(1f).testTag("onboarding_generate")) { Text(t("후보 3장 만들기", "Create three portraits"), fontFamily = bodyFont) }
                }
            }
        }
    }
}

@Composable
private fun CustomChoiceField(
    value: String,
    label: String,
    placeholder: String,
    tag: String,
    enabled: Boolean,
    onChange: (String) -> Unit,
) {
    val appearance = LocalAppearanceSettings.current
    val terminal = appearance.terminalChat
    val bodyFont = terminalFontFamily(appearance)
    var draft by remember(tag) { mutableStateOf(value) }
    LaunchedEffect(value) {
        if (value != draft) draft = value
    }
    OutlinedTextField(
        value = draft,
        onValueChange = { next ->
            val trimmed = next.filter { !it.isISOControl() }.take(36)
            draft = trimmed
            onChange(trimmed)
        },
        enabled = enabled,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = bodyFont),
        label = { Text(label, fontFamily = bodyFont) },
        placeholder = { Text(placeholder, fontFamily = bodyFont) },
        shape = RoundedCornerShape(if (terminal) 2.dp else 14.dp),
        modifier = Modifier.fillMaxWidth().testTag(tag),
    )
}

@Composable
private fun <T : Enum<T>> AvatarChoices(
    options: List<T>,
    selected: T,
    ko: Boolean,
    tag: String,
    enabled: Boolean,
    choose: (T) -> Unit,
) {
    val appearance = LocalAppearanceSettings.current
    val terminal = appearance.terminalChat
    val bodyFont = terminalFontFamily(appearance)
    val shape = RoundedCornerShape(if (terminal) 2.dp else 16.dp)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { option ->
                    val chosen = option == selected
                    Surface(
                        color = if (chosen) MiraPalette.Elevated else MiraPalette.Card,
                        shape = shape,
                        border = BorderStroke(if (chosen) 1.5.dp else if (terminal) 1.dp else .5.dp, if (chosen) MiraPalette.Sage else MiraPalette.Line),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 64.dp)
                            .selectable(chosen, enabled = enabled, role = Role.RadioButton, onClick = { choose(option) })
                            .testTag("onboarding_${tag}_${option.name}"),
                    ) {
                        Row(
                            Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (terminal && chosen) {
                                Text("›", color = MiraPalette.Sage, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold))
                            }
                            Text(
                                avatarChoiceLabel(option, ko),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontFamily = bodyFont,
                                    fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal,
                                ),
                            )
                        }
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun AvatarCandidateCard(candidate: AvatarCandidate, isSelected: Boolean, enabled: Boolean, ko: Boolean, choose: () -> Unit) {
    val appearance = LocalAppearanceSettings.current
    val terminal = appearance.terminalChat
    val bodyFont = terminalFontFamily(appearance)
    val image = candidate.image
    val bitmap = remember(image) { image?.let { BitmapFactory.decodeByteArray(it.png, 0, it.png.size)?.asImageBitmap() } }
    val caption = if (ko) "후보 ${candidate.index + 1}" else "Portrait ${candidate.index + 1}"
    val displayCaption = if (terminal) "[${candidate.index + 1}] $caption" else caption
    Surface(
        color = MiraPalette.Card,
        shape = RoundedCornerShape(if (terminal) 2.dp else 20.dp),
        border = BorderStroke(if (isSelected) 2.dp else if (terminal) 1.dp else .5.dp, if (isSelected) MiraPalette.Sage else MiraPalette.Line),
        modifier = Modifier
            .fillMaxWidth()
            .selectable(isSelected, enabled = enabled && bitmap != null, role = Role.RadioButton, onClick = choose)
            .testTag("onboarding_candidate_${candidate.index}")
            .semantics { selected = isSelected },
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                if (isSelected) "$displayCaption ✓" else displayCaption,
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = bodyFont),
                color = if (isSelected && terminal) MiraPalette.Sage else MiraPalette.Text,
            )
            if (bitmap != null) {
                Image(bitmap, caption, modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp).aspectRatio(1f), contentScale = ContentScale.Fit)
            } else if (candidate.status == AvatarCandidateStatus.FAILED) {
                Text(if (ko) "이 후보는 만들지 못했어요" else "This portrait could not be created", color = MiraPalette.Muted, fontFamily = bodyFont)
            } else {
                CircularProgressIndicator(Modifier.size(28.dp))
                Text(if (ko) "준비하고 있어요" else "Preparing this portrait", color = MiraPalette.Muted, fontFamily = bodyFont)
            }
        }
    }
}
