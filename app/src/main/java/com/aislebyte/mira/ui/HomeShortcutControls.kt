package com.aislebyte.mira.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.aislebyte.mira.shortcut.*

@Composable
internal fun HomeShortcutControls(state:HomeShortcutState,hasAvatar:Boolean,ko:Boolean,
    pin:()->Unit,allow:(Boolean)->Unit,preview:()->Unit,restore:()->Unit) {
    fun t(korean:String,english:String)=if(ko) korean else english
    HorizontalDivider(color=MiraPalette.Line)
    Text(t("홈 화면의 MIRA","MIRA on your home screen"),style=MaterialTheme.typography.titleSmall)
    Text(t("선택한 얼굴로 홈 화면 바로가기를 만들어요. 앱 목록의 기본 아이콘은 유지돼요. 선택한 이미지는 홈 화면 앱에 표시됩니다.",
        "Create a home shortcut using your selected portrait. The app-list icon stays the same. Your home-screen app receives the selected image."),
        style=MaterialTheme.typography.bodySmall,color=MiraPalette.Muted)
    Button(onClick=pin,enabled=state.checked && (state.supported || state.pinned) && hasAvatar && !state.busy,
        modifier=Modifier.fillMaxWidth().testTag("home_shortcut_pin")) {
        Text(if(state.pinned) t("선택한 이미지로 아이콘 갱신","Update shortcut portrait") else t("이 모습으로 홈 화면에 추가","Add this portrait to home screen"))
    }
    Text(when {
        state.stopping -> t("아이콘 복구를 요청했어요. 홈 화면의 응답을 기다리고 있어요.","Icon recovery requested. Waiting for your home-screen app.")
        state.restorePending || state.notice==HomeShortcutNotice.RECOVERY_PENDING -> t("아이콘 복구를 아직 확인하지 못했어요. 앱을 다시 열거나 아래 복구를 눌러 주세요.","Icon recovery has not been confirmed. Reopen MIRA or use Restore below.")
        state.notice==HomeShortcutNotice.FAILED -> t("홈 화면 아이콘을 변경하지 못했어요. 다시 시도해 주세요.","Could not update the home icon. Please try again.")
        !hasAvatar -> t("먼저 MIRA 외형을 선택하고 적용해 주세요.","Select and apply a MIRA portrait first.")
        !state.checked -> t("홈 화면 지원 여부 확인 중…","Checking home-screen support…")
        !state.supported && !state.pinned -> t("현재 홈 화면 앱에서 바로가기 추가를 지원하지 않아요.","Your home-screen app does not support adding shortcuts.")
        state.notice==HomeShortcutNotice.CONFIRM_ON_HOME -> t("휴대폰의 추가 확인 창에서 완료해 주세요. 취소하면 추가되지 않아요.","Confirm the home-screen prompt to finish adding. Cancelling will not add a shortcut.")
        state.pinned && state.look!=HomeIconLook.NORMAL -> t("일시적인 아이콘 연출 중이에요.","A temporary icon effect is active.")
        state.pinned -> t("홈 화면 바로가기가 추가되어 있어요.","Your home shortcut is available.")
        else -> t("추가 시 휴대폰에서 한 번 확인이 필요해요.","Your phone will ask you to confirm adding the shortcut.")
    },style=MaterialTheme.typography.bodySmall,color=MiraPalette.Muted,modifier=Modifier.testTag("home_shortcut_status"))
    val canToggle=state.allowed || (state.pinned && hasAvatar && !state.busy && !state.stopping)
    Row(Modifier.fillMaxWidth().toggleable(state.allowed,enabled=canToggle,
        role=Role.Switch,onValueChange=allow).testTag("home_shortcut_horror"),verticalAlignment=Alignment.CenterVertically) {
        Text(t("홈 화면 아이콘 공포 연출","Home icon horror effects"),Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)
        Switch(state.allowed,null,enabled=canToggle)
    }
    Text(t("이번 실행에서만 허용해요. 3단계·공포 허용·강도 1 이상에서 검증된 장면과 함께 변해요. 모션 감소 중에는 쉬어요. 원본 이미지는 유지됩니다.",
        "Permission lasts for this session. Validated scenes may change the icon in stage 3 with horror allowed and intensity above Off. Reduced motion pauses effects. The original portrait is preserved."),
        style=MaterialTheme.typography.bodySmall,color=MiraPalette.Muted)
    Text(t("약 30초 후 복구를 요청해요. 앱을 다시 열거나 연출을 끄면 복구해요. 홈 화면 반영 시점은 기기에 따라 달라요.",
        "Recovery is requested after about 30 seconds, on reopening MIRA, or when effects are turned off. Home-screen refresh timing varies by device."),
        style=MaterialTheme.typography.bodySmall,color=MiraPalette.Muted)
    OutlinedButton(onClick=preview,enabled=state.ready && state.pinned && hasAvatar && !state.busy && !state.stopping && !state.restorePending && state.cooldownSeconds==0,
        modifier=Modifier.fillMaxWidth().testTag("home_shortcut_preview")) {Text(if(state.cooldownSeconds>0) t("${state.cooldownSeconds}초 후 다시 시험","Try again in ${state.cooldownSeconds}s")
        else t("아이콘 연출 시험 · AI 호출 없음","Test icon effect · no AI call"))}
    OutlinedButton(onClick=restore,enabled=state.pinned || state.restorePending,
        modifier=Modifier.fillMaxWidth().testTag("home_shortcut_restore")) {Text(t("아이콘을 원래 모습으로","Restore the original portrait"))}
    Spacer(Modifier.height(4.dp))
}

